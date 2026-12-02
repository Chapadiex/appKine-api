package com.akine.organization.application;

import com.akine.organization.application.CobroDeSuscripcionService.CobroView;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.organization.spi.CompraDirectaPagada;
import com.akine.organization.spi.PagoARevisar;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Aplica a un intento lo que Mercado Pago informa de un pago (27/11/2026, spec §5, §6.2 a §6.5).
 *
 * <p>Es la <b>unica</b> entrada: la notificacion y la busqueda del retorno del usuario pasan por
 * aca. El primer paso es tomar el intento con {@code SELECT ... FOR UPDATE} en
 * {@code READ_COMMITTED}: si llegan a la vez dos notificaciones repetidas y la lectura del retorno
 * (spec §13.8), la primera registra el cobro y las otras releen {@code APROBADO} con el mismo
 * {@code pago_mp_id} y no hacen nada. El unique de {@code pago_mp_id} es la red de seguridad.
 *
 * <p><b>Sin excepciones como control de flujo.</b> Antes de registrar el cobro se miran la
 * suscripcion (tomada con su lock) y el centro: si no admiten el cobro el intento queda
 * {@code A_REVISAR}. Dejar que {@code CobroNoAdmitidoException} cruce el proxy de
 * {@code registrarPorPago} marcaria la transaccion para rollback y guardar {@code A_REVISAR}
 * despues terminaria en {@code UnexpectedRollbackException}. Cualquier otra excepcion se propaga:
 * la notificacion responde 500 y Mercado Pago reintenta.
 *
 * <p><b>Compra directa (tramo B).</b> Un intento {@code COMPRA} aprobado con el monto correcto
 * queda {@code APROBADO} <b>sin cobro</b>, su compra pasa a {@code PROVISIONANDO} y se publica
 * {@link CompraDirectaPagada}: el centro lo crea {@code identity} despues del commit, y el cobro se
 * registra recien cuando el centro existe. Un efecto lateral no puede revertir el dinero.
 */
@Service
public class ProcesadorDePago {

	private static final Logger log = LoggerFactory.getLogger(ProcesadorDePago.class);

	private final IntentoDePagoRepositoryPort intentos;
	private final SubscriptionRepositoryPort subscriptions;
	private final OrganizationRepositoryPort organizations;
	private final CobroDeSuscripcionService cobros;
	private final AuditTrail auditTrail;
	private final ApplicationEventPublisher eventos;
	private final CompraDirectaRepositoryPort compras;

	public ProcesadorDePago(IntentoDePagoRepositoryPort intentos, SubscriptionRepositoryPort subscriptions,
			OrganizationRepositoryPort organizations, CobroDeSuscripcionService cobros, AuditTrail auditTrail,
			ApplicationEventPublisher eventos, CompraDirectaRepositoryPort compras) {
		this.eventos = eventos;
		this.compras = compras;
		this.intentos = intentos;
		this.subscriptions = subscriptions;
		this.organizations = organizations;
		this.cobros = cobros;
		this.auditTrail = auditTrail;
	}

	/**
	 * Procesa un pago leido de la API de Mercado Pago (nunca del cuerpo de una notificacion).
	 *
	 * @return el estado guardado del intento despues de procesar, o {@code null} si ningun intento
	 *         tiene ese {@code external_reference}
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public EstadoDeIntento procesar(PagoInformado pago) {
		if (pago.referenciaExterna() == null) {
			log.warn("Pago de Mercado Pago sin external_reference: pago={}", pago.pagoId());
			return null;
		}
		Optional<IntentoDePago> encontrado = intentos.findByReferenciaForUpdate(pago.referenciaExterna());
		if (encontrado.isEmpty() && pago.pagoId() != null) {
			// Un cobro del debito automatico trae la referencia del debito: su intento se encuentra por
			// el pago (devolucion o acreditacion tardia, V71). Sin intento todavia, lo crea su aviso propio.
			encontrado = intentos.referenciaPorPagoMpId(pago.pagoId()).flatMap(intentos::findByReferenciaForUpdate);
		}
		if (encontrado.isEmpty()) {
			log.warn("Pago de Mercado Pago sin intento: pago={} referencia={}", pago.pagoId(),
					pago.referenciaExterna());
			return null;
		}
		IntentoDePago intento = encontrado.get();
		String status = pago.status() == null ? "" : pago.status().toLowerCase(Locale.ROOT);
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		switch (status) {
			case "approved" -> aprobado(intento, pago, ahora);
			case "pending", "in_process" -> pendiente(intento, pago);
			case "rejected", "cancelled" -> rechazado(intento, pago, ahora);
			case "refunded", "charged_back" -> devuelto(intento, pago, ahora);
			default -> log.info("Estado de Mercado Pago sin efecto: intento={} pago={} status={}",
					intento.getReferencia(), pago.pagoId(), pago.status());
		}
		return intento.getEstado();
	}

	private void aprobado(IntentoDePago intento, PagoInformado pago, Instant ahora) {
		switch (intento.getEstado()) {
			case APROBADO, A_REVISAR, DEVUELTO -> {
				if (!Objects.equals(intento.getPagoMpId(), pago.pagoId())) {
					segundoPagoAprobado(intento, pago, ahora);
				}
				return;
			}
			default -> {
				if (resueltoSinCobroPorLaPlataforma(intento, pago.pagoId())) {
					log.info("Aprobacion repetida de un pago que la plataforma cerro sin cobro: intento={} pago={}",
							intento.getReferencia(), pago.pagoId());
					return; // la plataforma ya lo resolvio sin cobro: una repeticion no lo reabre
				}
				// CREADO, PENDIENTE o RECHAZADO (un rechazo seguido de otro medio en la misma
				// preferencia): la plata entro y se procesa.
			}
		}
		String motivo = intento.esCompra() ? montoDistinto(intento, pago) : motivoDeRevision(intento, pago);
		if (motivo != null) {
			intento.aRevisar(pago.pagoId(), pago.status(), pago.statusDetail(), motivo, ahora);
			intentos.saveAndFlush(intento);
			compraDe(intento).ifPresent(compra -> {
				compra.aRevisar(CausaDeRevision.MONTO_DISTINTO, motivo);
				compras.saveAndFlush(compra);
			});
			auditar(intento, AuditEvents.PAGO_A_REVISAR, pago, Map.of("motivo", motivo), ahora);
			avisar(intento, motivo);
			log.warn("Pago aprobado que queda a revisar: intento={} pago={} motivo={}",
					intento.getReferencia(), pago.pagoId(), motivo);
			return;
		}
		if (intento.esCompra()) {
			compraAprobada(intento, pago, ahora);
			return;
		}
		CobroView cobro = cobros.registrarPorPago(intento.getOrganizationId(), intento.getMeses(),
				intento.getTotal(), intento.getTotalUsd(), intento.getId(), intento.getCreadoPor(), intento.esDeDebito());
		intento.aprobado(pago.pagoId(), pago.status(), pago.statusDetail(), cobro.id(), ahora);
		intentos.saveAndFlush(intento);
		auditar(intento, AuditEvents.PAGO_APROBADO, pago, Map.of("cobroId", String.valueOf(cobro.id())), ahora);
	}

	/**
	 * Compra directa aprobada con el monto correcto: el intento queda APROBADO sin cobro y la compra
	 * PROVISIONANDO. El evento lo escucha {@code identity} despues del commit; se publica solo aca,
	 * en la transicion real, asi que un aviso repetido no crea otro centro.
	 *
	 * <p>Solo si la compra todavia espera su pago. Una compra que la plataforma ya cerro (o que ya
	 * no espera pago por otro motivo) con un pago aprobado nuevo no crea nada: el intento queda
	 * A_REVISAR y se avisa, porque la plata entro y hay que devolverla en Mercado Pago.
	 */
	private void compraAprobada(IntentoDePago intento, PagoInformado pago, Instant ahora) {
		CompraDirecta compra = compraDe(intento)
				.orElseThrow(() -> new IllegalStateException("Intento de compra sin compra: " + intento.getReferencia()));
		if (compra.getEstado() != EstadoDeCompra.ESPERANDO_PAGO) {
			String motivo = "Pago aprobado " + pago.pagoId() + " para una compra " + compra.getEstado()
					+ ": no se crea el centro, devolvelo en Mercado Pago";
			intento.aRevisar(pago.pagoId(), pago.status(), pago.statusDetail(), motivo, ahora);
			intentos.saveAndFlush(intento);
			compra.segundoPago(motivo);
			compras.saveAndFlush(compra);
			auditar(intento, AuditEvents.PAGO_A_REVISAR, pago, Map.of("motivo", motivo), ahora);
			avisar(intento, motivo);
			log.warn("Pago aprobado para una compra que no esperaba pago: intento={} compra={} pago={}",
					intento.getReferencia(), compra.getEstado(), pago.pagoId());
			return;
		}
		intento.aprobadoSinCobro(pago.pagoId(), pago.status(), pago.statusDetail(), ahora);
		intentos.saveAndFlush(intento);
		compra.provisionando();
		compras.saveAndFlush(compra);
		auditar(intento, AuditEvents.PAGO_APROBADO, pago, Map.of("compraDirecta", "true"), ahora);
		eventos.publishEvent(new CompraDirectaPagada(intento.getReferencia()));
		log.info("Compra directa pagada, se crea el centro: intento={} pago={}", intento.getReferencia(), pago.pagoId());
	}

	private java.util.Optional<CompraDirecta> compraDe(IntentoDePago intento) {
		return intento.esCompra() ? compras.findByIntentoId(intento.getId()) : java.util.Optional.empty();
	}

	/**
	 * Otro pago aprobado para un intento que ya tiene el suyo (la misma preferencia pagada dos
	 * veces: volver atras en el checkout, o un efectivo pendiente que se acredita despues de una
	 * tarjeta). El intento no cambia —no se pisa el primer pago—, pero la plata entro: queda una
	 * fila {@code PAGO_A_REVISAR} para que la plataforma la vea. Junto con la transicion a
	 * {@code A_REVISAR}, es uno de los dos puntos que avisan a la plataforma.
	 */
	private void segundoPagoAprobado(IntentoDePago intento, PagoInformado pago, Instant ahora) {
		// Mercado Pago repite las notificaciones y este camino no cambia el intento: sin esta marca
		// cada repeticion sumaria otra fila y otro correo. Se mira con el intento tomado FOR UPDATE.
		if (intentos.existeAuditoriaDePago(intento.getId(), AuditEvents.PAGO_A_REVISAR, pago.pagoId())) {
			return;
		}
		String motivo = "segundo pago aprobado " + pago.pagoId() + " para un intento ya " + intento.getEstado();
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("motivo", motivo);
		detalles.put("monto", String.valueOf(pago.monto()));
		detalles.put("moneda", String.valueOf(pago.moneda()));
		auditar(intento, AuditEvents.PAGO_A_REVISAR, pago, detalles, ahora);
		avisar(intento, motivo);
		log.warn("Segundo pago aprobado para un intento con pago: intento={} estado={} registrado={} nuevo={} monto={} {}",
				intento.getReferencia(), intento.getEstado(), intento.getPagoMpId(), pago.pagoId(), pago.monto(),
				pago.moneda());
	}

	/** Por que un pago aprobado no puede registrarse como cobro, o {@code null} si puede. */
	private String motivoDeRevision(IntentoDePago intento, PagoInformado pago) {
		String montoDistinto = montoDistinto(intento, pago);
		if (montoDistinto != null) {
			return montoDistinto;
		}
		if (organizations.findByIdAndActiveTrue(intento.getOrganizationId()).isEmpty()) {
			return "El centro esta dado de baja";
		}
		// Con su lock, como el registro manual: el estado que se mira es el que se va a escribir.
		Optional<Subscription> subscription = subscriptions.findByOrganizationIdForUpdate(intento.getOrganizationId());
		if (subscription.isEmpty()) {
			return "El centro no tiene suscripcion";
		}
		SubscriptionStatus estado = subscription.get().getStatus();
		if (estado != SubscriptionStatus.PRUEBA && estado != SubscriptionStatus.ACTIVA) {
			return "La suscripcion esta " + estado + ": la plataforma decide si registra el cobro";
		}
		return null;
	}

	/** El monto o la moneda no son los cotizados, o {@code null} si coinciden. */
	private static String montoDistinto(IntentoDePago intento, PagoInformado pago) {
		if (pago.monto() == null || pago.monto().compareTo(intento.getTotal()) != 0
				|| !IntentoDePago.MONEDA.equals(pago.moneda())) {
			return "Mercado Pago informo " + pago.monto() + " " + pago.moneda() + " y se cotizo "
					+ intento.getTotal().toPlainString() + " " + intento.getMoneda();
		}
		return null;
	}

	private void pendiente(IntentoDePago intento, PagoInformado pago) {
		EstadoDeIntento estado = intento.getEstado();
		if (resueltoSinCobroPorLaPlataforma(intento, intento.getPagoMpId())) {
			// No se pisa el pago que la plataforma cerro ni su nota: un pago nuevo que se apruebe
			// despues entra por aprobado(), que lo procesa porque es otro pagoMpId.
			log.info("Pago pendiente para un intento que la plataforma cerro sin cobro: intento={} cerrado={} nuevo={}",
					intento.getReferencia(), intento.getPagoMpId(), pago.pagoId());
			return;
		}
		if (estado == EstadoDeIntento.CREADO || estado == EstadoDeIntento.PENDIENTE
				|| estado == EstadoDeIntento.RECHAZADO) {
			intento.pendiente(pago.pagoId(), pago.status(), pago.statusDetail());
			intentos.saveAndFlush(intento);
		}
	}

	private void rechazado(IntentoDePago intento, PagoInformado pago, Instant ahora) {
		EstadoDeIntento estado = intento.getEstado();
		boolean otroPagoPendiente = estado == EstadoDeIntento.PENDIENTE && intento.getPagoMpId() != null
				&& !intento.getPagoMpId().equals(pago.pagoId());
		if ((estado == EstadoDeIntento.CREADO || estado == EstadoDeIntento.PENDIENTE) && !otroPagoPendiente) {
			intento.rechazado(pago.pagoId(), pago.status(), pago.statusDetail(), ahora);
			intentos.saveAndFlush(intento);
		}
	}

	private void devuelto(IntentoDePago intento, PagoInformado pago, Instant ahora) {
		if (intento.getEstado() == EstadoDeIntento.A_REVISAR && Objects.equals(intento.getPagoMpId(), pago.pagoId())) {
			// Sin cobro no hay nada que revertir, pero la bandeja tiene que verlo: registrar el cobro
			// de ese intento queda bloqueado (PagoService.registrarCobroDeIntento).
			intento.devolucionInformada(pago.status(), pago.statusDetail());
			intentos.saveAndFlush(intento);
			// Compra directa a revisar devuelta: se cierra sola y el comprador ve DEVUELTA. Solo la
			// primera vez: Mercado Pago repite el aviso y la compra ya cerrada no vuelve a avisar.
			compraDe(intento).filter(c -> c.getEstado() == EstadoDeCompra.A_REVISAR).ifPresent(compra -> {
				cerrarPorDevolucion(compra, pago);
				auditar(intento, AuditEvents.PAGO_DEVUELTO, pago, Map.of("compraDirecta", "true"), ahora);
				avisar(intento, "Mercado Pago informo el pago " + pago.pagoId() + " como " + pago.status()
						+ ": la compra se cerro sin crear el centro");
			});
			log.warn("Pago a revisar devuelto en Mercado Pago, sin efecto sobre cobros: intento={} pago={} status={}",
					intento.getReferencia(), pago.pagoId(), pago.status());
			return;
		}
		if (intento.getEstado() != EstadoDeIntento.APROBADO
				|| !Objects.equals(intento.getPagoMpId(), pago.pagoId())) {
			log.info("Devolucion sin efecto: intento={} estado={} pago={}", intento.getReferencia(),
					intento.getEstado(), pago.pagoId());
			return;
		}
		intento.devuelto(pago.status(), pago.statusDetail(), ahora);
		intentos.saveAndFlush(intento);
		if (intento.getCobroId() == null) {
			// Compra directa devuelta antes de terminar el alta: no hay cobro que revertir, la compra
			// se cierra sola (el comprador ve DEVUELTA) y el alta que corra despues relee la compra
			// CERRADA y no crea el centro (tramo B §9.3).
			compraDe(intento).ifPresent(compra -> cerrarPorDevolucion(compra, pago));
		}
		auditar(intento, AuditEvents.PAGO_DEVUELTO, pago, Map.of(), ahora);
		avisar(intento, "Mercado Pago informo el pago " + pago.pagoId() + " como " + pago.status());
		log.warn("Pago devuelto: intento={} pago={} status={}", intento.getReferencia(), pago.pagoId(), pago.status());
	}

	private void cerrarPorDevolucion(CompraDirecta compra, PagoInformado pago) {
		compra.devueltaAntesDelAlta("Devuelto en Mercado Pago (" + pago.status() + ") antes de crear el centro");
		compras.saveAndFlush(compra);
	}

	/** {@code refunded} o {@code charged_back}: Mercado Pago devolvio la plata. */
	static boolean esDevolucion(String estadoMp) {
		return estadoMp != null && switch (estadoMp.toLowerCase(Locale.ROOT)) {
			case "refunded", "charged_back" -> true;
			default -> false;
		};
	}

	/**
	 * La plataforma cerro el intento sin cobro con ese pago. Se mira la fila de auditoria, no el
	 * estado: es la marca que queda aunque el intento cambie despues.
	 */
	private boolean resueltoSinCobroPorLaPlataforma(IntentoDePago intento, String pagoMpId) {
		return pagoMpId != null && intentos.existeAuditoriaDePago(intento.getId(),
				AuditEvents.PAGO_RESUELTO_SIN_COBRO, pagoMpId);
	}

	/** Le avisa a la plataforma, en la misma transaccion: si el cambio no se guarda, el aviso tampoco. */
	private void avisar(IntentoDePago intento, String motivo) {
		String nombre = nombreDelCentro(intento);
		eventos.publishEvent(new PagoARevisar(intento.getOrganizationId(), nombre, intento.getReferencia(),
				motivo, intento.getEstado().name()));
	}

	/** El nombre del centro; en una compra directa sin centro todavia, el que se compro. */
	String nombreDelCentro(IntentoDePago intento) {
		if (intento.getOrganizationId() != null) {
			return organizations.findById(intento.getOrganizationId()).map(o -> o.getName())
					.orElse("Centro " + intento.getOrganizationId());
		}
		return compraDe(intento).map(c -> c.getNombreCentro() + " (compra directa)").orElse("Compra directa");
	}

	private void auditar(IntentoDePago intento, String evento, PagoInformado pago, Map<String, String> extra,
			Instant ahora) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", intento.getReferencia().toString());
		detalles.put("pagoMpId", String.valueOf(pago.pagoId()));
		detalles.put("estadoMp", String.valueOf(pago.status()));
		detalles.put("total", intento.getTotal().toPlainString());
		detalles.putAll(extra);
		auditTrail.record(new AuditEntry(intento.getOrganizationId(), null, null, evento,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), null, intento.getEstado().name(),
				detalles, null, AuditEvents.correlationId(), ahora));
	}
}
