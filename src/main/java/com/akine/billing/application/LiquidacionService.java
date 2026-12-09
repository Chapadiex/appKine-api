package com.akine.billing.application;

import com.akine.billing.domain.FinanciadorPago;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.Presentacion;
import com.akine.billing.domain.PresentacionAjuste;
import com.akine.billing.domain.exception.ObligacionNotAccessibleException;
import com.akine.billing.domain.exception.ObligacionYaPresentadaException;
import com.akine.billing.domain.exception.PresentacionEstadoInvalidoException;
import com.akine.billing.domain.exception.PresentacionNotAccessibleException;
import com.akine.billing.domain.exception.PresentacionSaldoInsuficienteException;
import com.akine.billing.domain.port.FinanciadorPagoRepositoryPort;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.billing.domain.port.PresentacionAjusteRepositoryPort;
import com.akine.billing.domain.port.PresentacionItemRepositoryPort;
import com.akine.billing.domain.port.PresentacionRepositoryPort;
import com.akine.billing.domain.port.TotalesDeCuentaCorriente;
import com.akine.billing.domain.port.TotalesPorFinanciador;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que pasa despues de presentar una liquidacion: entra la plata, se explican las diferencias y
 * se sabe cuanto debe cada obra social y desde cuando (RQ-LIQ-01 a 07, V59).
 *
 * <h2>El pago se imputa a liquidaciones, no a renglones</h2>
 *
 * <p>Decision del usuario del 28/11/2026. La obra social paga un importe global: repartirlo a mano
 * entre sesiones seria inventar un dato que ella no informo. Lo que si informa es <b>que no paga</b>
 * —el debito, renglon por renglon— y <b>que descuenta</b> —la retencion, sobre el total—. Con eso
 * el renglon se deduce solo: al cerrar la liquidacion, cada sesion queda paga por lo presentado
 * menos su debito. No hay tabla de imputaciones por renglon.
 *
 * <h2>Un ingreso, varias liquidaciones</h2>
 *
 * <p>Una transferencia suele pagar mas de una liquidacion. {@link #ingresar} la reparte: cada parte es
 * un pago contra su liquidacion —el mismo {@link FinanciadorPagoService#registrar} de siempre, con su
 * asiento en caja— y todas comparten {@code ingresoId}. Todo o nada: si una parte no entra, no entra
 * ninguna.
 *
 * <p><b>Lo imputado tiene que sumar lo ingresado.</b> No hay "pago a cuenta" sin destino: plata que
 * entro y no se sabe que paga es exactamente lo que este circuito existe para evitar.
 */
@Service
public class LiquidacionService {

	/** Tope de liquidaciones por ingreso: una transferencia paga unas pocas, no un archivo. */
	public static final int MAXIMO_DE_IMPUTACIONES = 50;

	/** Cuantos pagos muestra el estado de cuenta. */
	static final int ULTIMOS_PAGOS = 30;

	private static final Logger log = LoggerFactory.getLogger(LiquidacionService.class);

	private final PresentacionRepositoryPort presentaciones;
	private final PresentacionItemRepositoryPort items;
	private final PresentacionAjusteRepositoryPort ajustes;
	private final FinanciadorPagoRepositoryPort pagos;
	private final ObligacionRepositoryPort obligaciones;
	private final FinanciadorPagoService pagosDeFinanciador;
	private final PresentacionAcceso acceso;
	private final AuditTrail auditTrail;

	@SuppressWarnings("checkstyle:ParameterNumber")
	public LiquidacionService(
			PresentacionRepositoryPort presentaciones,
			PresentacionItemRepositoryPort items,
			PresentacionAjusteRepositoryPort ajustes,
			FinanciadorPagoRepositoryPort pagos,
			ObligacionRepositoryPort obligaciones,
			FinanciadorPagoService pagosDeFinanciador,
			PresentacionAcceso acceso,
			AuditTrail auditTrail) {

		this.presentaciones = presentaciones;
		this.items = items;
		this.ajustes = ajustes;
		this.pagos = pagos;
		this.obligaciones = obligaciones;
		this.pagosDeFinanciador = pagosDeFinanciador;
		this.acceso = acceso;
		this.auditTrail = auditTrail;
	}

	// =================================================================================
	// Comandos y vistas
	// =================================================================================

	/** Cuanto de un ingreso va a una liquidacion. */
	public record Imputacion(long presentacionId, BigDecimal importe) {
	}

	/** La plata que entro, y a que liquidaciones corresponde. */
	public record Ingreso(
			BigDecimal importe, MedioDePago medio, LocalDate fechaPago, String referencia,
			String idempotencyKey, List<Imputacion> imputaciones) {
	}

	public record IngresoView(UUID ingresoId, BigDecimal importe, List<FinanciadorPagoView> pagos) {
	}

	public record AjusteView(
			long id, long presentacionId, String tipo, BigDecimal importe, String motivo, Instant registradoEn) {

		static AjusteView de(PresentacionAjuste ajuste) {
			return new AjusteView(ajuste.getId(), ajuste.getPresentacionId(), ajuste.getTipo().name(),
					ajuste.getImporte(), ajuste.getMotivo(), ajuste.getRegistradoEn());
		}
	}

	/** Saldo pendiente segun cuanto hace que se presento. */
	public record TramoDeAntiguedad(String tramo, BigDecimal saldo, int liquidaciones) {
	}

	@SuppressWarnings("checkstyle:RecordComponentNumber")
	public record LiquidacionConSaldo(
			long presentacionId, long consultorioId, Integer numero, LocalDate periodoDesde, LocalDate periodoHasta,
			String estado, BigDecimal totalPresentado, BigDecimal totalDebitado, BigDecimal totalRetenido,
			BigDecimal totalCobrado, BigDecimal saldo, Instant presentadaEn, int diasDesdePresentada) {
	}

	@SuppressWarnings("checkstyle:RecordComponentNumber")
	public record EstadoDeCuenta(
			long financiadorId, String financiadorNombre, BigDecimal totalPresentado, BigDecimal totalDebitado,
			BigDecimal totalRetenido, BigDecimal totalCobrado, BigDecimal saldo, BigDecimal sinPresentar,
			int prestacionesSinPresentar, List<TramoDeAntiguedad> antiguedad,
			List<LiquidacionConSaldo> liquidaciones, List<FinanciadorPagoView> pagos) {
	}

	/** Una fila del resumen de todas las obras sociales: el estado de cuenta sin el detalle. */
	public record ResumenDeFinanciador(
			long financiadorId, String financiadorNombre, BigDecimal totalPresentado, BigDecimal totalDebitado,
			BigDecimal totalRetenido, BigDecimal totalCobrado, BigDecimal saldo, BigDecimal sinPresentar,
			int prestacionesSinPresentar) {
	}

	// =================================================================================
	// RQ-LIQ-01 a 03 — el ingreso
	// =================================================================================

	/**
	 * Registra un ingreso de la obra social repartido entre una o varias liquidaciones de la sede.
	 *
	 * <p>Reintento seguro: con la misma {@code idempotencyKey} cada parte encuentra su pago ya
	 * registrado y el ingreso vuelve igual, sin mover ningun saldo dos veces.
	 *
	 * @throws IllegalArgumentException               sin imputaciones, una liquidacion repetida, o lo
	 *                                                imputado no suma lo ingresado (400)
	 * @throws PresentacionNotAccessibleException     una liquidacion no existe en la sede, o es de otro
	 *                                                financiador (404)
	 * @throws PresentacionSaldoInsuficienteException una parte supera lo que esa liquidacion espera (409)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public IngresoView ingresar(OperatingActor actor, long consultorioId, long financiadorId, Ingreso ingreso) {
		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);
		acceso.exigirFinanciador(organizationId, financiadorId);
		exigirBienImputado(ingreso);

		for (Imputacion imputacion : ingreso.imputaciones()) {
			Presentacion liquidacion = presentaciones
					.findByIdInScope(organizationId, consultorioId, imputacion.presentacionId())
					.orElseThrow(() -> new PresentacionNotAccessibleException(imputacion.presentacionId()));
			if (liquidacion.getFinanciadorId() != financiadorId) {
				// Una liquidacion de otra obra social: para quien paga no existe.
				throw new PresentacionNotAccessibleException(imputacion.presentacionId());
			}
		}

		String clave = ingreso.idempotencyKey();
		UUID ingresoId = clave == null
				? UUID.randomUUID()
				: UUID.nameUUIDFromBytes((organizationId + ":" + clave).getBytes(StandardCharsets.UTF_8));

		List<FinanciadorPagoView> partes = new ArrayList<>();
		for (Imputacion imputacion : ingreso.imputaciones()) {
			partes.add(pagosDeFinanciador.registrar(actor, consultorioId, imputacion.presentacionId(),
					new PresentacionCommands.Pago(imputacion.importe(), ingreso.medio(), ingreso.fechaPago(),
							ingreso.referencia(), clave == null ? null : clave + ":" + imputacion.presentacionId()),
					ingresoId));
		}
		log.info("Ingreso de financiador registrado: ingresoId={} financiadorId={} importe={} liquidaciones={}",
				ingresoId, financiadorId, ingreso.importe(), partes.size());
		return new IngresoView(ingresoId, ingreso.importe(), partes);
	}

	private static void exigirBienImputado(Ingreso ingreso) {
		List<Imputacion> imputaciones = ingreso.imputaciones();
		if (imputaciones == null || imputaciones.isEmpty()) {
			throw new IllegalArgumentException("Hay que indicar a que liquidaciones corresponde el ingreso");
		}
		if (imputaciones.size() > MAXIMO_DE_IMPUTACIONES) {
			throw new IllegalArgumentException(
					"Un ingreso no se reparte en mas de " + MAXIMO_DE_IMPUTACIONES + " liquidaciones");
		}
		Set<Long> vistas = new HashSet<>();
		BigDecimal imputado = BigDecimal.ZERO;
		for (Imputacion imputacion : imputaciones) {
			if (imputacion.importe() == null || imputacion.importe().signum() <= 0) {
				throw new IllegalArgumentException("Cada imputacion lleva un importe positivo");
			}
			if (!vistas.add(imputacion.presentacionId())) {
				throw new IllegalArgumentException(
						"La liquidacion " + imputacion.presentacionId() + " aparece dos veces en el ingreso");
			}
			imputado = imputado.add(imputacion.importe());
		}
		if (ingreso.importe() == null || imputado.compareTo(ingreso.importe()) != 0) {
			throw new IllegalArgumentException("Lo imputado (" + imputado.toPlainString()
					+ ") no suma lo ingresado (" + (ingreso.importe() == null ? "sin importe"
					: ingreso.importe().toPlainString()) + "): cada peso que entra tiene que corresponder a una "
					+ "liquidacion");
		}
	}

	// =================================================================================
	// RQ-LIQ-05 — retenciones y descuentos
	// =================================================================================

	/**
	 * Registra una retencion o un descuento de la obra social sobre una liquidacion presentada.
	 *
	 * <p>Baja el saldo igual que un pago o un debito, con el mismo {@code UPDATE} condicional: si la
	 * liquidacion cambio de estado o el importe no entra en lo que queda por explicar, no se registra nada.
	 *
	 * @throws PresentacionEstadoInvalidoException    la liquidacion no esta presentada (409)
	 * @throws PresentacionSaldoInsuficienteException el ajuste supera el saldo (409)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public AjusteView registrarAjuste(
			OperatingActor actor, long consultorioId, long presentacionId,
			PresentacionAjuste.Tipo tipo, BigDecimal importe, String motivo) {

		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);
		Presentacion liquidacion = exigirLiquidacion(organizationId, consultorioId, presentacionId);

		Instant ahora = Instant.now();
		// Se valida ANTES de mover el saldo: el constructor rechaza tipo, importe o motivo invalidos.
		PresentacionAjuste nuevo = new PresentacionAjuste(organizationId, consultorioId, presentacionId, tipo,
				importe, motivo, ahora, actor.accountId());

		if (presentaciones.registrarRetencion(organizationId, presentacionId, importe) == 0) {
			Presentacion actual = exigirLiquidacion(organizationId, consultorioId, presentacionId);
			if (!actual.getEstado().estaEnCurso()) {
				throw new PresentacionEstadoInvalidoException(
						presentacionId, actual.getEstado().name(), "PRESENTADA o FACTURADA");
			}
			throw new PresentacionSaldoInsuficienteException(presentacionId, importe, actual.getSaldo());
		}
		PresentacionAjuste guardado = ajustes.guardar(nuevo);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("presentacionId", String.valueOf(presentacionId));
		detalles.put("financiadorId", String.valueOf(liquidacion.getFinanciadorId()));
		detalles.put("tipo", tipo.name());
		detalles.put("importe", importe.toPlainString());
		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(), AuditEvents.PRESENTACION_AJUSTE_REGISTRADO,
				AuditEvents.ENTITY_PRESENTACION, presentacionId, null, null, detalles, guardado.getMotivo(),
				AuditEvents.correlationId(), ahora));
		return AjusteView.de(guardado);
	}

	/** Las retenciones y descuentos de una liquidacion, para su detalle. */
	@Transactional(readOnly = true)
	public List<AjusteView> ajustesDe(OperatingActor actor, long consultorioId, long presentacionId) {
		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);
		exigirLiquidacion(organizationId, consultorioId, presentacionId);
		return ajustes.findDeLaPresentacion(organizationId, presentacionId).stream().map(AjusteView::de).toList();
	}

	// =================================================================================
	// RQ-LIQ-06 — el resto de un debito que no se vuelve a presentar
	// =================================================================================

	/**
	 * Da de baja, con motivo, lo que queda de una deuda del financiador cobrada en parte.
	 *
	 * <p>Es la otra salida del resto de un debito parcial: presentarlo de nuevo, o resignarlo. Una deuda
	 * que esta viva en una liquidacion no se da de baja —primero se resuelve la liquidacion—, y una que
	 * nunca se cobro se anula por el camino de siempre.
	 *
	 * @return el importe dado de baja
	 * @throws ObligacionYaPresentadaException   la deuda esta en una liquidacion viva (409)
	 * @throws IllegalStateException             no es una deuda de financiador cobrada en parte (409)
	 * @throws OptimisticLockingFailureException la version quedo vieja (409)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public BigDecimal darDeBajaElSaldo(
			OperatingActor actor, long consultorioId, long obligacionId, String motivo, long expectedVersion) {

		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);

		Obligacion obligacion = obligaciones.findByIdInScope(organizationId, consultorioId, obligacionId)
				.orElseThrow(() -> new ObligacionNotAccessibleException(obligacionId));
		if (obligacion.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException("La obligacion " + obligacionId
					+ " cambio desde que se leyo: version " + expectedVersion + " contra " + obligacion.getVersion());
		}
		items.findVivoDeLaObligacion(organizationId, obligacionId).ifPresent(vivo -> {
			throw new ObligacionYaPresentadaException(obligacionId, vivo.getPresentacionId());
		});

		Instant ahora = Instant.now();
		String estadoAnterior = obligacion.getEstado().name();
		BigDecimal resignado = obligacion.darDeBajaElSaldo(motivo, ahora, actor.accountId());
		Obligacion guardada = obligaciones.save(obligacion);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("financiadorId", String.valueOf(guardada.getFinanciadorId()));
		detalles.put("importeDadoDeBaja", resignado.toPlainString());
		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(), AuditEvents.OBLIGACION_SALDO_DADO_DE_BAJA,
				"Obligacion", obligacionId, estadoAnterior, guardada.getEstado().name(), detalles,
				motivo.strip(), AuditEvents.correlationId(), ahora));
		log.info("Saldo de obligacion dado de baja: obligacionId={} importe={}", obligacionId, resignado);
		return resignado;
	}

	// =================================================================================
	// RQ-LIQ-07 — cuanto debe la obra social y desde cuando
	// =================================================================================

	/**
	 * El estado de cuenta de una obra social: totales, lo que falta presentar, las liquidaciones con
	 * saldo y su antiguedad, y los ultimos pagos. <b>De toda la organizacion</b>, igual que la cuenta
	 * corriente: la relacion comercial no es de una sede. La sede de la ruta solo decide el acceso.
	 */
	@Transactional(readOnly = true)
	public EstadoDeCuenta estadoDeCuenta(OperatingActor actor, long consultorioId, long financiadorId) {
		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);
		acceso.exigirFinanciador(organizationId, financiadorId);

		TotalesDeCuentaCorriente totales = presentaciones.sumarCuentaCorriente(organizationId, financiadorId);
		Instant ahora = Instant.now();
		List<LiquidacionConSaldo> conSaldo = presentaciones
				.findConSaldoDelFinanciador(organizationId, financiadorId).stream()
				.map(liquidacion -> conAntiguedad(liquidacion, ahora))
				.toList();

		Object[] sinPresentar = obligaciones.resumirSinPresentarDelFinanciador(organizationId, financiadorId)
				.stream().findFirst().orElse(new Object[] {BigDecimal.ZERO, 0L});

		return new EstadoDeCuenta(
				financiadorId, acceso.nombreDe(organizationId, financiadorId),
				totales.presentado(), totales.debitado(), presentaciones.sumarRetenido(organizationId, financiadorId),
				totales.cobrado(), totales.saldo(),
				new BigDecimal(String.valueOf(sinPresentar[0])).setScale(2, java.math.RoundingMode.UNNECESSARY),
				((Number) sinPresentar[1]).intValue(),
				tramos(conSaldo), conSaldo,
				pagos.findUltimosDelFinanciador(organizationId, financiadorId, ULTIMOS_PAGOS).stream()
						.map(pago -> FinanciadorPagoView.de(pago, null))
						.toList());
	}

	/**
	 * Quien esta al dia y quien debe: una fila por obra social con liquidaciones vivas o con
	 * prestaciones sin presentar, las que deben primero y de mayor a menor saldo. Las mismas cuentas
	 * que {@link #estadoDeCuenta}, en dos consultas agrupadas y no una por financiador. De toda la
	 * organizacion; la sede de la ruta solo decide el acceso.
	 */
	@Transactional(readOnly = true)
	public List<ResumenDeFinanciador> resumenDeFinanciadores(OperatingActor actor, long consultorioId) {
		long organizationId = PresentacionAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperar(actor, organizationId, consultorioId);

		Map<Long, TotalesPorFinanciador> totales = new LinkedHashMap<>();
		for (TotalesPorFinanciador fila : presentaciones.sumarCuentasPorFinanciador(organizationId)) {
			totales.put(fila.financiadorId(), fila);
		}
		Map<Long, Object[]> sinPresentar = new LinkedHashMap<>();
		for (Object[] fila : obligaciones.resumirSinPresentarPorFinanciador(organizationId)) {
			sinPresentar.put(((Number) fila[0]).longValue(), fila);
		}
		Set<Long> ids = new java.util.LinkedHashSet<>(totales.keySet());
		ids.addAll(sinPresentar.keySet());

		BigDecimal cero = BigDecimal.ZERO.setScale(2);
		List<ResumenDeFinanciador> resumen = new ArrayList<>();
		for (Long id : ids) {
			TotalesPorFinanciador t = totales.getOrDefault(id,
					new TotalesPorFinanciador(id, null, null, null, null, null));
			Object[] pendiente = sinPresentar.get(id);
			BigDecimal importeSinPresentar = pendiente == null ? cero
					: new BigDecimal(String.valueOf(pendiente[1])).setScale(2, java.math.RoundingMode.UNNECESSARY);
			int cantidadSinPresentar = pendiente == null ? 0 : ((Number) pendiente[2]).intValue();
			resumen.add(new ResumenDeFinanciador(
					id, acceso.nombreDe(organizationId, id), t.presentado(), t.debitado(), t.retenido(),
					t.cobrado(), t.saldo(), importeSinPresentar, cantidadSinPresentar));
		}
		resumen.sort(java.util.Comparator
				.comparing(ResumenDeFinanciador::saldo, java.util.Comparator.reverseOrder())
				.thenComparing(r -> r.financiadorNombre() == null ? "" : r.financiadorNombre(),
						String.CASE_INSENSITIVE_ORDER));
		return resumen;
	}

	private static LiquidacionConSaldo conAntiguedad(Presentacion liquidacion, Instant ahora) {
		Instant presentada = liquidacion.getConfirmadaEn();
		int dias = presentada == null ? 0 : (int) Math.max(0, Duration.between(presentada, ahora).toDays());
		return new LiquidacionConSaldo(
				liquidacion.getId(), liquidacion.getConsultorioId(), liquidacion.getNumero(),
				liquidacion.getPeriodoDesde(), liquidacion.getPeriodoHasta(), liquidacion.getEstado().name(),
				liquidacion.getTotalPresentado(), liquidacion.getTotalDebitado(), liquidacion.getTotalRetenido(),
				liquidacion.getTotalCobrado(), liquidacion.getSaldo(), presentada, dias);
	}

	/** Los cuatro tramos, siempre los cuatro y en orden: uno vacio tambien es un dato. */
	static List<TramoDeAntiguedad> tramos(List<LiquidacionConSaldo> conSaldo) {
		String[] nombres = {"HASTA_30", "DE_31_A_60", "DE_61_A_90", "MAS_DE_90"};
		BigDecimal[] saldos = new BigDecimal[nombres.length];
		int[] cuentas = new int[nombres.length];
		java.util.Arrays.fill(saldos, BigDecimal.ZERO.setScale(2));
		for (LiquidacionConSaldo liquidacion : conSaldo) {
			int dias = liquidacion.diasDesdePresentada();
			int tramo = dias <= 30 ? 0 : dias <= 60 ? 1 : dias <= 90 ? 2 : 3;
			saldos[tramo] = saldos[tramo].add(liquidacion.saldo());
			cuentas[tramo]++;
		}
		List<TramoDeAntiguedad> resultado = new ArrayList<>();
		for (int i = 0; i < nombres.length; i++) {
			resultado.add(new TramoDeAntiguedad(nombres[i], saldos[i], cuentas[i]));
		}
		return resultado;
	}

	private Presentacion exigirLiquidacion(long organizationId, long consultorioId, long presentacionId) {
		return presentaciones.findByIdInScope(organizationId, consultorioId, presentacionId)
				.orElseThrow(() -> new PresentacionNotAccessibleException(presentacionId));
	}
}
