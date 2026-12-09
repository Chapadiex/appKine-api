package com.akine.organization.application;

import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.PreferenciaCreada;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.SubscriptionCobro;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.exception.CobroNoAdmitidoException;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.IntentoNoARevisarException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.PagoDevueltoEnMercadoPagoException;
import com.akine.organization.domain.exception.PagoNoAdmitidoException;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Pagar la suscripcion con Mercado Pago desde el centro (27/11/2026, spec §6.1 y §6.4).
 *
 * <h2>Tres transacciones cortas y la pasarela afuera</h2>
 *
 * <p>Crear el pago es: guardar el intento con la cotizacion congelada, pedir la preferencia a
 * Mercado Pago y guardar lo que respondio. La llamada HTTP va <b>entre</b> dos transacciones y no
 * dentro de una: no se retiene una conexion del pool durante hasta 15 s de red, y si Mercado Pago
 * falla el intento queda RECHAZADO con el detalle en una transaccion propia que se confirma igual
 * (una excepcion que cruza un {@code @Transactional} se llevaria puesta esa escritura).
 *
 * <h2>Idempotencia</h2>
 *
 * <p>Por {@code Idempotency-Key} y centro, con unique en la base: la misma clave devuelve el mismo
 * intento y el mismo {@code initPoint}; con otra cantidad de meses es 409
 * {@code idempotency-key-conflict}. Dos pedidos simultaneos con la misma clave chocan contra el
 * unique y el perdedor relee el del ganador (READ COMMITTED, el default de PostgreSQL).
 */
@Service
public class PagoService {

	private static final Logger log = LoggerFactory.getLogger(PagoService.class);

	private static final int CLAVE_MAXIMA = 100;

	private final IntentoDePagoRepositoryPort intentos;
	private final SubscriptionRepositoryPort subscriptions;
	private final ContratacionService contratacion;
	private final CotizadorDeSuscripcion cotizador;
	private final PasarelaDePago pasarela;
	private final AccountIdentityDirectory cuentas;
	private final AuditTrail auditTrail;
	private final ProcesadorDePago procesador;
	private final CobroDeSuscripcionService cobros;
	private final OrganizationRepositoryPort organizations;
	private final CompraDirectaRepositoryPort compras;
	private final DebitoAutomaticoService debitos;
	private final TransactionTemplate tx;

	/** Una compra directa PROVISIONANDO sin novedades por mas de esto se cuenta a revisar (tramo B §9.4). */
	static final Duration ALTA_TRABADA_DESPUES_DE = Duration.ofMinutes(5);

	public PagoService(IntentoDePagoRepositoryPort intentos, SubscriptionRepositoryPort subscriptions,
			ContratacionService contratacion, CotizadorDeSuscripcion cotizador, PasarelaDePago pasarela,
			AccountIdentityDirectory cuentas, AuditTrail auditTrail, ProcesadorDePago procesador,
			CobroDeSuscripcionService cobros, OrganizationRepositoryPort organizations,
			CompraDirectaRepositoryPort compras, PlatformTransactionManager transactionManager,
			DebitoAutomaticoService debitos) {
		this.debitos = debitos;
		this.compras = compras;
		this.cobros = cobros;
		this.organizations = organizations;
		this.procesador = procesador;
		this.intentos = intentos;
		this.subscriptions = subscriptions;
		this.contratacion = contratacion;
		this.cotizador = cotizador;
		this.pasarela = pasarela;
		this.cuentas = cuentas;
		this.auditTrail = auditTrail;
		this.tx = new TransactionTemplate(transactionManager);
	}

	/** Intento recien creado (o el mismo, si la clave se repite) y la URL de Checkout Pro. */
	public record PagoIniciado(UUID intentoId, String initPoint) {
	}

	/**
	 * Crea el intento y la preferencia de Mercado Pago.
	 *
	 * @throws IntentoDePagoNotFoundException si el pago en linea esta apagado (404)
	 * @throws PagoNoAdmitidoException        si la suscripcion esta SUSPENDIDA o CANCELADA guardada (409)
	 * @throws com.akine.organization.domain.exception.PrecioNoDefinidoException si falta un precio (409)
	 * @throws PagoNoDisponibleException      si Mercado Pago no respondio (502); el intento queda RECHAZADO
	 * @throws IdempotencyKeyConflictException si la clave ya se uso con otra cantidad de meses (409)
	 */
	public PagoIniciado crear(long organizationId, int meses, long actorAccountId, String idempotencyKey) {
		exigirHabilitada();
		if (meses < 1 || meses > SubscriptionCobro.MESES_MAXIMOS) {
			throw new IllegalArgumentException("Los meses van de 1 a " + SubscriptionCobro.MESES_MAXIMOS);
		}
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > CLAVE_MAXIMA) {
			throw new IllegalArgumentException("El header Idempotency-Key es obligatorio, de hasta "
					+ CLAVE_MAXIMA + " caracteres");
		}
		String clave = idempotencyKey.strip();

		Optional<IntentoDePago> previo = leerPorClave(organizationId, clave);
		if (previo.isPresent()) {
			return repetido(previo.get(), meses, clave);
		}
		// Con el debito AUTORIZADO no se paga por periodo; uno PENDIENTE se cancela (debito §5.7).
		debitos.prepararPagoPorPeriodo(organizationId, actorAccountId);
		Nuevo nuevo;
		try {
			nuevo = tx.execute(estado -> guardarNuevo(organizationId, meses, actorAccountId, clave));
		} catch (DataIntegrityViolationException carrera) {
			// Otro pedido con la misma clave gano el unique entre la lectura y el insert.
			IntentoDePago ganador = leerPorClave(organizationId, clave).orElseThrow(() -> carrera);
			return repetido(ganador, meses, clave);
		}
		return pedirPreferencia(nuevo, actorAccountId);
	}

	/**
	 * Un intento del centro por su referencia publica (spec §6.4).
	 *
	 * <p>Si todavia esta {@code CREADO} o {@code PENDIENTE}, o {@code RECHAZADO} con preferencia (una
	 * tarjeta rechazada y otro medio aprobado en la misma preferencia), se busca el pago en Mercado Pago por
	 * {@code external_reference} y se procesa por el mismo camino que la notificacion: el retorno
	 * del usuario no depende de que la notificacion llegue. La busqueda va fuera de toda
	 * transaccion, y si falla la lectura responde igual con lo que hay guardado.
	 */
	public IntentoDePagoView ver(long organizationId, UUID intentoId) {
		exigirHabilitada();
		IntentoDePago intento = leer(organizationId, intentoId);
		// El estado guardado, no el efectivo: un pago aprobado justo antes de que venza la
		// preferencia se recoge igual al volver.
		if (!puedeCambiarEnMercadoPago(intento)) {
			return IntentoDePagoView.de(intento, Instant.now());
		}
		try {
			Optional<PagoInformado> pago = pasarela.buscarPorReferencia(intentoId);
			if (pago.isPresent() && intentoId.equals(pago.get().referenciaExterna())) {
				procesador.procesar(pago.get());
				intento = leer(organizationId, intentoId);
			}
		} catch (RuntimeException falla) {
			log.warn("No se pudo consultar el pago en Mercado Pago al leer el intento: intento={} motivo={}",
					intentoId, falla.getMessage());
		}
		return IntentoDePagoView.de(intento, Instant.now());
	}

	/**
	 * Lo que un pago de Mercado Pago todavia puede cambiar. Un RECHAZADO sin preferencia no llego a
	 * Mercado Pago; uno que la plataforma cerro sin cobro lo protege {@link ProcesadorDePago}.
	 */
	static boolean puedeCambiarEnMercadoPago(IntentoDePago intento) {
		return switch (intento.getEstado()) {
			case CREADO, PENDIENTE -> true;
			case RECHAZADO -> intento.getPreferenciaId() != null;
			default -> false;
		};
	}

	private IntentoDePago leer(long organizationId, UUID intentoId) {
		return tx.execute(estado -> intentos.findByOrganizationIdAndReferencia(organizationId, intentoId))
				.orElseThrow(() -> new IntentoDePagoNotFoundException("No existe el intento de pago " + intentoId));
	}

	/** Los ultimos intentos del centro, el mas nuevo primero. */
	@Transactional(readOnly = true)
	public List<IntentoDePagoView> listar(long organizationId) {
		exigirHabilitada();
		Instant ahora = Instant.now();
		return intentos.findTop50ByOrganizationIdOrderByCreatedAtDescIdDesc(organizationId).stream()
				.map(intento -> IntentoDePagoView.de(intento, ahora))
				.toList();
	}


	// --- Bandeja de la plataforma (spec §6.3, §8) ---------------------------------------------------

	/**
	 * Bandeja global, los mas nuevos primero. No depende de que el pago este habilitado: es consulta.
	 * Con {@code A_REVISAR} suma las compras directas trabadas en PROVISIONANDO (tramo B §9.4).
	 */
	@Transactional(readOnly = true)
	public Page<IntentoDePagoDePlataformaView> listarParaPlataforma(
			EstadoDeIntento estado, String q, Pageable pageable) {
		Instant ahora = Instant.now();
		Instant trabadaAntesDe = ahora.minus(ALTA_TRABADA_DESPUES_DE);
		var pagina = intentos.buscar(estado, q, trabadaAntesDe, pageable);
		Map<Long, String> nombres = new HashMap<>();
		organizations.findAllById(pagina.getContent().stream().map(IntentoDePago::getOrganizationId)
						.filter(java.util.Objects::nonNull).toList())
				.forEach(o -> nombres.put(o.getId(), o.getName()));
		Map<Long, CompraDirecta> comprasPorIntento = new HashMap<>();
		List<Long> deCompra = pagina.getContent().stream().filter(IntentoDePago::esCompra).map(IntentoDePago::getId)
				.toList();
		if (!deCompra.isEmpty()) {
			compras.findAllByIntentoIdIn(deCompra).forEach(c -> comprasPorIntento.put(c.getIntentoId(), c));
		}
		return pagina.map(i -> {
			CompraDirecta compra = comprasPorIntento.get(i.getId());
			return IntentoDePagoDePlataformaView.de(i, nombre(i, nombres.get(i.getOrganizationId()), compra), compra,
					trabadaAntesDe, ahora);
		});
	}

	/** Lo que la bandeja cuenta a revisar: intentos A_REVISAR y compras trabadas en PROVISIONANDO. */
	@Transactional(readOnly = true)
	public long cantidadARevisar() {
		return intentos.countByEstado(EstadoDeIntento.A_REVISAR)
				+ compras.contarTrabadas(Instant.now().minus(ALTA_TRABADA_DESPUES_DE));
	}

	private static String nombre(IntentoDePago intento, String nombreDelCentro, CompraDirecta compra) {
		if (nombreDelCentro != null) {
			return nombreDelCentro;
		}
		if (compra != null) {
			return compra.getNombreCentro();
		}
		return "Centro " + intento.getOrganizationId();
	}

	/**
	 * Registra el cobro de un intento A_REVISAR con los meses y el total congelados. El intento se
	 * toma FOR UPDATE en READ_COMMITTED, como lo hace el procesador, para no pisarse con una
	 * notificacion; el estado de la suscripcion se mira antes de escribir y no se usa la excepcion
	 * de {@code registrarPorPago} como control de flujo.
	 *
	 * @throws com.akine.organization.domain.exception.CobroNoAdmitidoException suscripcion SUSPENDIDA
	 *         o CANCELADA guardada: la plataforma la reactiva primero (409 de siempre)
	 * @throws PagoDevueltoEnMercadoPagoException si Mercado Pago ya informo el pago devuelto o con
	 *         contracargo (409)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public IntentoDePagoDePlataformaView registrarCobroDeIntento(UUID referencia, long actorAccountId) {
		IntentoDePago intento = aRevisar(referencia);
		if (intento.esCompra()) {
			// Sin centro no hay suscripcion donde registrarlo: el cobro lo registra el alta.
			throw new CompraNoReintentableException("Es una compra directa: el cobro se registra al crear el "
					+ "centro. Usá Reintentar el alta, o resolvelo sin cobro");
		}
		if (ProcesadorDePago.esDevolucion(intento.getEstadoMp())) {
			throw new PagoDevueltoEnMercadoPagoException(intento.getPagoMpId(), intento.getEstadoMp());
		}
		Subscription subscription = subscriptions.findByOrganizationIdForUpdate(intento.getOrganizationId())
				.orElseThrow(() -> new OrganizationNotFoundException(intento.getOrganizationId()));
		if (subscription.getStatus() != SubscriptionStatus.PRUEBA
				&& subscription.getStatus() != SubscriptionStatus.ACTIVA) {
			throw new CobroNoAdmitidoException(intento.getOrganizationId(), subscription.getStatus());
		}
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		CobroDeSuscripcionService.CobroView cobro = cobros.registrarPorPago(intento.getOrganizationId(),
				intento.getMeses(), intento.getTotal(), intento.getTotalUsd(), intento.getId(), actorAccountId);
		intento.cobroRegistradoPorLaPlataforma(cobro.id(), ahora);
		intentos.saveAndFlush(intento);
		auditarResolucion(intento, AuditEvents.PAGO_COBRO_REGISTRADO, actorAccountId, ahora,
				Map.of("cobroId", String.valueOf(cobro.id())));
		return vista(intento, ahora);
	}

	/** Cierra un intento A_REVISAR sin cobro: queda RECHAZADO y la nota explica por que. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public IntentoDePagoDePlataformaView resolverSinCobro(UUID referencia, String nota, long actorAccountId) {
		if (nota == null || nota.isBlank() || nota.strip().length() > 200) {
			throw new IllegalArgumentException("La nota es obligatoria y admite hasta 200 caracteres");
		}
		IntentoDePago intento = aRevisar(referencia);
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		intento.resueltoSinCobro(nota.strip(), ahora);
		intentos.saveAndFlush(intento);
		if (intento.esCompra()) {
			// Compra directa cerrada por la plataforma (devolucion en Mercado Pago): no se reintenta mas.
			compras.findByIntentoId(intento.getId()).ifPresent(compra -> {
				compra.cerrada(nota.strip());
				compras.saveAndFlush(compra);
			});
		}
		auditarResolucion(intento, AuditEvents.PAGO_RESUELTO_SIN_COBRO, actorAccountId, ahora,
				Map.of("nota", nota.strip(), "pagoMpId", String.valueOf(intento.getPagoMpId())));
		return vista(intento, ahora);
	}

	private IntentoDePago aRevisar(UUID referencia) {
		IntentoDePago intento = intentos.findByReferenciaForUpdate(referencia)
				.orElseThrow(() -> new IntentoDePagoNotFoundException("No existe el intento de pago " + referencia));
		if (intento.getEstado() != EstadoDeIntento.A_REVISAR) {
			throw new IntentoNoARevisarException(intento.getEstado());
		}
		return intento;
	}

	private IntentoDePagoDePlataformaView vista(IntentoDePago intento, Instant ahora) {
		CompraDirecta compra = intento.esCompra() ? compras.findByIntentoId(intento.getId()).orElse(null) : null;
		String nombreDelCentro = intento.getOrganizationId() == null ? null
				: organizations.findById(intento.getOrganizationId()).map(o -> o.getName()).orElse(null);
		return IntentoDePagoDePlataformaView.de(intento, nombre(intento, nombreDelCentro, compra), compra,
				ahora.minus(ALTA_TRABADA_DESPUES_DE), ahora);
	}

	/** La vista de la bandeja de un intento, para quien reintenta el alta de una compra. */
	@Transactional(readOnly = true)
	public IntentoDePagoDePlataformaView verParaPlataforma(UUID referencia) {
		IntentoDePago intento = intentos.findCompraByReferencia(referencia)
				.orElseThrow(() -> new IntentoDePagoNotFoundException("No existe el intento de pago " + referencia));
		return vista(intento, Instant.now());
	}

	private void auditarResolucion(IntentoDePago intento, String evento, long actorAccountId, Instant ahora,
			Map<String, String> extra) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", intento.getReferencia().toString());
		detalles.put("total", intento.getTotal().toPlainString());
		detalles.putAll(extra);
		auditTrail.record(new AuditEntry(intento.getOrganizationId(), null, actorAccountId, evento,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), EstadoDeIntento.A_REVISAR.name(),
				intento.getEstado().name(), detalles, null, AuditEvents.correlationId(), ahora));
	}

	private void exigirHabilitada() {
		if (!pasarela.habilitada()) {
			throw new IntentoDePagoNotFoundException("El pago en linea esta apagado en este despliegue");
		}
	}

	private Optional<IntentoDePago> leerPorClave(long organizationId, String clave) {
		return tx.execute(estado -> intentos.findByOrganizationIdAndIdempotencyKey(organizationId, clave));
	}

	private record Nuevo(IntentoDePago intento, String planNombre) {
	}

	private Nuevo guardarNuevo(long organizationId, int meses, long actorAccountId, String clave) {
		// FOR UPDATE: serializa contra activar el debito automatico del mismo centro (V68).
		Subscription subscription = subscriptions.findByOrganizationIdForUpdate(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		debitos.exigirSinDebitoAutorizado(organizationId);
		// El estado GUARDADO, no el efectivo: una suspension manual de la plataforma frena el pago;
		// una vencida por falta de pago (que tambien opera como SUSPENDIDA) es justo quien paga.
		if (subscription.getStatus() == SubscriptionStatus.SUSPENDIDA
				|| subscription.getStatus() == SubscriptionStatus.CANCELADA) {
			throw new PagoNoAdmitidoException(subscription.getStatus());
		}
		ContratacionView vista = contratacion.ver(organizationId);
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Cotizacion cotizacion = cotizador.cotizar(vista.planCode(), vista.servicios(), vista.adicionales(), meses, ahora);
		IntentoDePago intento = intentos.saveAndFlush(new IntentoDePago(organizationId, subscription.getId(),
				vista.planCode(), vista.servicios(), vista.adicionales(), meses, cotizacion.mensualUsd(),
				cotizacion.porcentajeDescuento(), cotizacion.totalUsd(), cotizacion.arsPorUsd(), cotizacion.totalArs(),
				clave, actorAccountId, ahora));

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", intento.getReferencia().toString());
		detalles.put("meses", String.valueOf(meses));
		detalles.put("total", intento.getTotal().toPlainString());
		detalles.put("moneda", intento.getMoneda());
		detalles.put("totalUsd", intento.getTotalUsd().toPlainString());
		detalles.put("arsPorUsd", intento.getArsPorUsd().toPlainString());
		auditTrail.record(new AuditEntry(organizationId, null, actorAccountId, AuditEvents.PAGO_INTENTO_CREADO,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), null, EstadoDeIntento.CREADO.name(),
				detalles, null, AuditEvents.correlationId(), ahora));
		return new Nuevo(intento, vista.planNombre());
	}

	private PagoIniciado pedirPreferencia(Nuevo nuevo, long actorAccountId) {
		IntentoDePago intento = nuevo.intento();
		int meses = intento.getMeses();
		SolicitudDePreferencia solicitud = new SolicitudDePreferencia(intento.getReferencia(),
				"AKINE — " + nuevo.planNombre() + " — " + meses + (meses == 1 ? " mes" : " meses"),
				intento.getTotal(), intento.getMoneda(), intento.getExpiraEn(), emailDe(actorAccountId), null,
				intento.getOrganizationId());
		PreferenciaCreada preferencia;
		try {
			preferencia = pasarela.crearPreferencia(solicitud);
		} catch (RuntimeException falla) {
			String detalle = falla instanceof PagoNoDisponibleException
					? falla.getMessage() : "Error inesperado al crear la preferencia";
			log.warn("No se pudo crear la preferencia de Mercado Pago: intento={} motivo={}",
					intento.getReferencia(), detalle);
			actualizar(intento, i -> i.sinPreferencia(detalle, Instant.now()));
			throw falla instanceof PagoNoDisponibleException noDisponible
					? noDisponible : new PagoNoDisponibleException(detalle, falla);
		}
		actualizar(intento, i -> i.preferenciaCreada(preferencia.preferenciaId(), preferencia.initPoint()));
		return new PagoIniciado(intento.getReferencia(), preferencia.initPoint());
	}

	private void actualizar(IntentoDePago leido, Consumer<IntentoDePago> cambio) {
		tx.executeWithoutResult(estado -> {
			IntentoDePago intento = intentos
					.findByOrganizationIdAndReferencia(leido.getOrganizationId(), leido.getReferencia())
					.orElseThrow();
			cambio.accept(intento);
			intentos.saveAndFlush(intento);
		});
	}

	/** Un reintento con la misma clave: el mismo intento, si se pidio lo mismo. */
	private static PagoIniciado repetido(IntentoDePago intento, int meses, String clave) {
		if (intento.getMeses() != meses) {
			throw new IdempotencyKeyConflictException(clave);
		}
		if (intento.getInitPoint() != null) {
			return new PagoIniciado(intento.getReferencia(), intento.getInitPoint());
		}
		if (intento.getEstado() == EstadoDeIntento.RECHAZADO) {
			throw new PagoNoDisponibleException(intento.getDetalleEstadoMp() == null
					? "Mercado Pago no respondio" : intento.getDetalleEstadoMp());
		}
		// El primer pedido todavia esta esperando a Mercado Pago.
		throw new PagoNoDisponibleException("El pago se esta creando; reintenta en unos segundos");
	}

	private String emailDe(long accountId) {
		AccountIdentity identidad = cuentas.identidadesDe(List.of(accountId)).get(accountId);
		return identidad == null ? null : identidad.email();
	}
}
