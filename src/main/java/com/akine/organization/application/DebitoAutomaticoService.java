package com.akine.organization.application;

import com.akine.organization.application.PasarelaDePago.SolicitudDeSuscripcion;
import com.akine.organization.application.PasarelaDePago.SuscripcionCreada;
import com.akine.organization.application.PasarelaDePago.SuscripcionInformada;
import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.EstadoDeDebito;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.exception.DebitoAutomaticoActivoException;
import com.akine.organization.domain.exception.DebitoAutomaticoNotFoundException;
import com.akine.organization.domain.exception.DebitoAutomaticoYaActivoException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.PagoEnCursoException;
import com.akine.organization.domain.exception.PagoNoAdmitidoException;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.port.DebitoAutomaticoRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Activar, ver y cancelar el debito automatico de la suscripcion (01/12/2026,
 * docs/diseno/AKINE-debito-automatico.md §5).
 *
 * <p>Igual que {@link PagoService}: transacciones cortas y la llamada a Mercado Pago entre ellas,
 * nunca dentro de una. Activar guarda el debito PENDIENTE, crea la suscripcion y guarda lo que
 * respondio; si Mercado Pago falla, el debito queda CANCELADO ("no se pudo crear") y se responde 502.
 *
 * <p>El interruptor {@code akine.pago.debito.enabled} frena solo el alta (§6.5): ver y cancelar un
 * debito que ya existe siguen andando mientras el pago en linea este prendido.
 */
@Service
public class DebitoAutomaticoService {

	private static final Logger log = LoggerFactory.getLogger(DebitoAutomaticoService.class);

	private static final int CLAVE_MAXIMA = 100;

	private static final int EMAIL_MAXIMO = 254;

	/** Cuantos cobros del debito se muestran en Suscripcion. */
	private static final int ULTIMOS_COBROS = 6;

	private final DebitoAutomaticoRepositoryPort debitos;
	private final SubscriptionRepositoryPort subscriptions;
	private final ContratacionService contratacion;
	private final CotizadorDeSuscripcion cotizador;
	private final PasarelaDePago pasarela;
	private final IntentoDePagoRepositoryPort intentos;
	private final ProcesadorDeDebito procesador;
	private final AuditTrail auditTrail;
	private final TransactionTemplate tx;
	private final boolean altaHabilitada;

	public DebitoAutomaticoService(DebitoAutomaticoRepositoryPort debitos, SubscriptionRepositoryPort subscriptions,
			ContratacionService contratacion, CotizadorDeSuscripcion cotizador, PasarelaDePago pasarela,
			IntentoDePagoRepositoryPort intentos, ProcesadorDeDebito procesador, AuditTrail auditTrail,
			PlatformTransactionManager transactionManager,
			@Value("${akine.pago.debito.enabled:false}") boolean altaHabilitada) {
		this.debitos = debitos;
		this.subscriptions = subscriptions;
		this.contratacion = contratacion;
		this.cotizador = cotizador;
		this.pasarela = pasarela;
		this.intentos = intentos;
		this.procesador = procesador;
		this.auditTrail = auditTrail;
		this.tx = new TransactionTemplate(transactionManager);
		this.altaHabilitada = altaHabilitada;
	}

	/** Debito recien creado (o el mismo, si la clave se repite) y la URL para autorizarlo. */
	public record DebitoIniciado(UUID referencia, String initPoint) {
	}

	/** Si en este despliegue se puede activar un debito nuevo (y recalcular montos). */
	public boolean altaHabilitada() {
		return altaHabilitada && pasarela.habilitada();
	}

	/**
	 * Primer cobro del debito (§5.2): al vencer lo ya pagado, o la prueba gratis; si ya vencio, ahora.
	 * Asi el centro nunca paga dos veces el mismo periodo.
	 */
	public static Instant inicioDelDebito(SubscriptionStatus estado, Instant pruebaHasta, Instant pagadoHasta,
			Instant ahora) {
		if (pagadoHasta != null && pagadoHasta.isAfter(ahora)) {
			return pagadoHasta;
		}
		if (estado == SubscriptionStatus.PRUEBA && pruebaHasta != null && pruebaHasta.isAfter(ahora)) {
			return pruebaHasta;
		}
		return ahora;
	}

	/**
	 * Crea el debito y la suscripcion de Mercado Pago.
	 *
	 * @throws DebitoAutomaticoNotFoundException si el alta esta apagada (404)
	 * @throws DebitoAutomaticoYaActivoException si ya hay un debito vivo (409)
	 * @throws PagoEnCursoException              si hay un pago por periodo sin terminar (409)
	 * @throws PagoNoAdmitidoException           si la suscripcion esta SUSPENDIDA o CANCELADA guardada (409)
	 * @throws PagoNoDisponibleException         si Mercado Pago no respondio (502)
	 */
	public DebitoIniciado activar(long organizationId, String emailPagador, long actorAccountId,
			String idempotencyKey) {
		if (!altaHabilitada()) {
			throw new DebitoAutomaticoNotFoundException("El debito automatico esta apagado en este despliegue");
		}
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > CLAVE_MAXIMA) {
			throw new IllegalArgumentException("El header Idempotency-Key es obligatorio, de hasta "
					+ CLAVE_MAXIMA + " caracteres");
		}
		if (emailPagador == null || emailPagador.isBlank() || emailPagador.strip().length() > EMAIL_MAXIMO) {
			throw new IllegalArgumentException("El correo de la cuenta de Mercado Pago es obligatorio");
		}
		String clave = idempotencyKey.strip();
		String email = emailPagador.strip();

		Optional<DebitoAutomatico> previo = debitos.findByOrganizationIdAndIdempotencyKey(organizationId, clave);
		if (previo.isPresent()) {
			return repetido(previo.get());
		}
		Nuevo nuevo;
		try {
			nuevo = tx.execute(estado -> guardarNuevo(organizationId, email, actorAccountId, clave));
		} catch (DataIntegrityViolationException carrera) {
			// Gano otro pedido: con la misma clave se devuelve el suyo; si no, ya hay uno vivo.
			return debitos.findByOrganizationIdAndIdempotencyKey(organizationId, clave).map(this::repetido)
					.orElseThrow(DebitoAutomaticoYaActivoException::new);
		}
		DebitoAutomatico debito = nuevo.debito();
		SuscripcionCreada creada;
		try {
			creada = pasarela.crearSuscripcion(new SolicitudDeSuscripcion(debito.getReferencia(),
					"AKINE — " + nuevo.planNombre() + " — mensual", debito.getMontoArs(), email, nuevo.inicio(),
					debito.getOrganizationId()));
		} catch (RuntimeException falla) {
			log.warn("No se pudo crear la suscripcion de Mercado Pago: debito={} motivo={}", debito.getReferencia(),
					falla.getMessage());
			actualizar(debito.getId(), d -> d.cancelar("No se pudo crear en Mercado Pago", null, ahora()));
			throw falla instanceof PagoNoDisponibleException noDisponible
					? noDisponible : new PagoNoDisponibleException("Error inesperado al crear la suscripcion");
		}
		actualizar(debito.getId(), d -> d.creadoEnMercadoPago(creada.preapprovalId(), creada.initPoint()));
		return new DebitoIniciado(debito.getReferencia(), creada.initPoint());
	}

	/**
	 * La misma clave otra vez. Si aquel intento fallo en Mercado Pago (CANCELADO) se responde 502 para
	 * que el cliente pruebe con otra clave; si todavia no tiene URL (otro pedido con la misma clave en
	 * vuelo), 409. Nunca un 201 sin initPoint, que deja la pantalla trabada.
	 */
	private DebitoIniciado repetido(DebitoAutomatico debito) {
		if (debito.getEstado() == EstadoDeDebito.CANCELADO) {
			throw new PagoNoDisponibleException("La activacion anterior no se completo en Mercado Pago");
		}
		if (debito.getInitPoint() == null) {
			throw new DebitoAutomaticoYaActivoException();
		}
		return new DebitoIniciado(debito.getReferencia(), debito.getInitPoint());
	}

	private record Nuevo(DebitoAutomatico debito, String planNombre, Instant inicio) {
	}

	private Nuevo guardarNuevo(long organizationId, String email, long actorAccountId, String clave) {
		// FOR UPDATE: serializa contra un pago por periodo del mismo centro (PagoService.guardarNuevo).
		Subscription subscription = subscriptions.findByOrganizationIdForUpdate(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		if (subscription.getStatus() == SubscriptionStatus.SUSPENDIDA
				|| subscription.getStatus() == SubscriptionStatus.CANCELADA) {
			throw new PagoNoAdmitidoException(subscription.getStatus());
		}
		Instant ahora = ahora();
		if (debitos.findVivo(organizationId).isPresent()) {
			throw new DebitoAutomaticoYaActivoException();
		}
		if (intentos.existeAbierto(organizationId, ahora)) {
			throw new PagoEnCursoException();
		}
		ContratacionView vista = contratacion.ver(organizationId);
		Cotizacion cotizacion = cotizador.cotizar(vista.planCode(), vista.servicios(), vista.adicionales(), 1, ahora);
		DebitoAutomatico debito = debitos.saveAndFlush(new DebitoAutomatico(organizationId, subscription.getId(),
				email, cotizacion.totalArs(), cotizacion.totalUsd(), cotizacion.arsPorUsd(), clave, actorAccountId));
		Instant inicio = inicioDelDebito(subscription.getStatus(), subscription.getPruebaHasta(),
				subscription.getPagadoHasta(), ahora);
		auditar(debito, AuditEvents.DEBITO_AUTOMATICO_CREADO, actorAccountId,
				Map.of("inicio", inicio.toString()), ahora);
		return new Nuevo(debito, vista.planNombre(), inicio);
	}

	/**
	 * El debito vivo del centro. Si sigue PENDIENTE se consulta a Mercado Pago (el retorno del centro
	 * no depende de que la notificacion llegue); si esta autorizado, se pide la fecha del proximo
	 * cobro. Las dos consultas van fuera de toda transaccion y si fallan se responde con lo guardado.
	 */
	public DebitoAutomaticoView ver(long organizationId) {
		exigirPasarela();
		DebitoAutomatico debito = debitos.findVivo(organizationId)
				.orElseThrow(() -> new DebitoAutomaticoNotFoundException("El centro no tiene debito automatico"));
		Instant proximoCobro = null;
		if (debito.getPreapprovalId() != null && debito.getEstado() != EstadoDeDebito.PAUSADO) {
			Optional<SuscripcionInformada> informada = consultar(debito.getPreapprovalId());
			if (informada.isPresent() && debito.getEstado() == EstadoDeDebito.PENDIENTE) {
				procesador.procesarSuscripcion(informada.get());
				debito = debitos.findById(debito.getId()).orElse(debito);
				if (debito.getEstado() == EstadoDeDebito.CANCELADO) {
					throw new DebitoAutomaticoNotFoundException("El debito automatico se cancelo en Mercado Pago");
				}
			}
			proximoCobro = informada.map(SuscripcionInformada::proximoCobro).orElse(null);
		}
		return DebitoAutomaticoView.de(debito, proximoCobro, cobrosDe(debito), ahora());
	}

	private Optional<SuscripcionInformada> consultar(String preapprovalId) {
		try {
			return pasarela.consultarSuscripcion(preapprovalId);
		} catch (RuntimeException falla) {
			log.warn("No se pudo consultar la suscripcion de Mercado Pago: preapproval={} motivo={}", preapprovalId,
					falla.getMessage());
			return Optional.empty();
		}
	}

	private List<DebitoAutomaticoView.CobroDelDebito> cobrosDe(DebitoAutomatico debito) {
		return intentos.findTop50ByOrganizationIdOrderByCreatedAtDescIdDesc(debito.getOrganizationId()).stream()
				.filter(i -> debito.getId().equals(i.getDebitoId()))
				.limit(ULTIMOS_COBROS)
				.map(i -> new DebitoAutomaticoView.CobroDelDebito(i.getCreatedAt(), i.getTotal(), i.getEstado()))
				.toList();
	}

	/** El centro cancela su debito. Si Mercado Pago no responde, 502 y nada cambia. */
	public void cancelarPorCentro(long organizationId, long actorAccountId) {
		cancelar(organizationId, "centro", actorAccountId);
	}

	/** La plataforma cancela el debito de un centro. Si Mercado Pago no responde, 502 y nada cambia. */
	public void cancelarPorPlataforma(long organizationId, long actorAccountId) {
		cancelar(organizationId, "plataforma", actorAccountId);
	}

	private void cancelar(long organizationId, String motivo, long actorAccountId) {
		exigirPasarela();
		DebitoAutomatico debito = debitos.findVivo(organizationId)
				.orElseThrow(() -> new DebitoAutomaticoNotFoundException("El centro no tiene debito automatico"));
		if (debito.getPreapprovalId() != null) {
			cancelarEnMercadoPago(debito.getPreapprovalId());
		}
		cancelarLocal(debito.getId(), motivo, actorAccountId);
	}

	/**
	 * Antes de un pago por periodo (§5.7): con el debito AUTORIZADO, 409; uno PENDIENTE se cancela,
	 * porque el centro eligio pagar a mano. Si Mercado Pago no responde al cancelarlo, 502 y el pago
	 * no se crea: un debito que se autorizara despues cobraria el mismo mes otra vez.
	 */
	public void prepararPagoPorPeriodo(long organizationId, long actorAccountId) {
		Optional<DebitoAutomatico> vivo = debitos.findVivo(organizationId);
		if (vivo.isEmpty()) {
			return;
		}
		DebitoAutomatico debito = vivo.get();
		if (debito.getEstado() == EstadoDeDebito.AUTORIZADO) {
			throw new DebitoAutomaticoActivoException();
		}
		if (debito.getEstado() == EstadoDeDebito.PENDIENTE) {
			if (debito.getPreapprovalId() != null) {
				cancelarEnMercadoPago(debito.getPreapprovalId());
			}
			cancelarLocal(debito.getId(), "reemplazado por pago manual", actorAccountId);
		}
	}

	/**
	 * La plataforma suspendio o cancelo el centro (§5.6): el debito se cancela despues del commit.
	 * La suspension no se traba si Mercado Pago no responde: el debito queda con la cancelacion
	 * pendiente y el job la reintenta.
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public void alFrenarElCentro(CentroFrenadoPorLaPlataforma evento) {
		try {
			cancelarPorEstadoDelCentro(evento.organizationId());
		} catch (RuntimeException falla) {
			log.warn("No se pudo cancelar el debito del centro frenado: centro={} motivo={}", evento.organizationId(),
					falla.getMessage());
		}
	}

	/** Cancela el debito de un centro frenado; si Mercado Pago no responde, deja la cancelacion pendiente. */
	public void cancelarPorEstadoDelCentro(long organizationId) {
		Optional<DebitoAutomatico> vivo = debitos.findVivo(organizationId);
		if (vivo.isEmpty()) {
			return;
		}
		DebitoAutomatico debito = vivo.get();
		String motivo = "centro suspendido o cancelado por la plataforma";
		if (debito.getPreapprovalId() != null) {
			try {
				cancelarEnMercadoPago(debito.getPreapprovalId());
			} catch (RuntimeException falla) {
				log.warn("Mercado Pago no cancelo el debito del centro frenado; queda pendiente: debito={}",
						debito.getReferencia());
				actualizar(debito.getId(), d -> d.marcarCancelacionPendiente(motivo));
				return;
			}
		}
		cancelarLocal(debito.getId(), motivo, null);
	}

	/**
	 * Cancela la suscripcion en Mercado Pago. Si falla pero Mercado Pago ya la tiene cancelada (por
	 * ejemplo, se perdio su aviso), sigue: si no, un debito vivo trabaria el alta y el pago manual.
	 */
	void cancelarEnMercadoPago(String preapprovalId) {
		try {
			pasarela.cancelarSuscripcion(preapprovalId);
		} catch (RuntimeException falla) {
			boolean yaCancelada = consultar(preapprovalId)
					.map(s -> "cancelled".equalsIgnoreCase(s.status()))
					.orElse(false);
			if (!yaCancelada) {
				throw falla;
			}
		}
	}

	/** Exige que el centro no tenga el debito AUTORIZADO; se llama con la suscripcion tomada FOR UPDATE. */
	public void exigirSinDebitoAutorizado(long organizationId) {
		if (debitos.existsAutorizado(organizationId)) {
			throw new DebitoAutomaticoActivoException();
		}
	}

	/** Hay un debito AUTORIZADO en el centro: silencia los avisos de "por vencer" y esconde el pago por periodo. */
	public boolean autorizado(long organizationId) {
		return debitos.existsAutorizado(organizationId);
	}

	private void cancelarLocal(long debitoId, String motivo, Long actorAccountId) {
		tx.executeWithoutResult(estado -> debitos.findById(debitoId).ifPresent(debito -> {
			Instant ahora = ahora();
			if (debito.cancelar(motivo, actorAccountId, ahora)) {
				debitos.saveAndFlush(debito);
				auditar(debito, AuditEvents.DEBITO_AUTOMATICO_CANCELADO, actorAccountId, Map.of("motivo", motivo), ahora);
			}
		}));
	}

	private void actualizar(long debitoId, Consumer<DebitoAutomatico> cambio) {
		tx.executeWithoutResult(estado -> debitos.findById(debitoId).ifPresent(debito -> {
			cambio.accept(debito);
			debitos.saveAndFlush(debito);
		}));
	}

	private void exigirPasarela() {
		if (!pasarela.habilitada()) {
			throw new DebitoAutomaticoNotFoundException("El pago en linea esta apagado en este despliegue");
		}
	}

	private void auditar(DebitoAutomatico debito, String evento, Long actorAccountId, Map<String, String> extra,
			Instant ahora) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("debitoId", debito.getReferencia().toString());
		detalles.put("montoArs", debito.getMontoArs().toPlainString());
		detalles.putAll(extra);
		auditTrail.record(new AuditEntry(debito.getOrganizationId(), null, actorAccountId, evento,
				AuditEvents.ENTITY_DEBITO_AUTOMATICO, debito.getId(), null, debito.getEstado().name(), detalles, null,
				AuditEvents.correlationId(), ahora));
	}

	private static Instant ahora() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}
}
