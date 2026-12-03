package com.akine.organization.application;

import com.akine.organization.application.PasarelaDePago.CobroAutorizado;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.SuscripcionInformada;
import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.DebitoAutomaticoMonto;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.port.DebitoAutomaticoRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.AvisoDeDebitoAutomatico;
import com.akine.organization.spi.PagoARevisar;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aplica lo que Mercado Pago informa del debito automatico (01/12/2026,
 * docs/diseno/AKINE-debito-automatico.md §5.3 y §5.4), siempre leido de su API y nunca del cuerpo
 * de la notificacion.
 *
 * <p><b>Serializacion.</b> Todo arranca tomando el debito {@code FOR UPDATE} en {@code READ_COMMITTED}:
 * dos notificaciones del mismo cobro se ordenan y la segunda ve el intento de la primera.
 *
 * <p><b>Cada cobro es un intento de pago</b> de un mes, con clave {@code debito:<cobro>}. Despues de
 * crearlo, lo procesa {@link ProcesadorDePago} como cualquier pago: el registro del cobro, el
 * segundo pago, la suscripcion suspendida que manda a revisar y la devolucion son las de siempre.
 * Lo unico propio es el monto valido: uno que AKINE fijo alguna vez para el debito, o el pendiente
 * (§6.3).
 */
@Service
public class ProcesadorDeDebito {

	private static final Logger log = LoggerFactory.getLogger(ProcesadorDeDebito.class);

	private final DebitoAutomaticoRepositoryPort debitos;
	private final IntentoDePagoRepositoryPort intentos;
	private final ContratacionService contratacion;
	private final ProcesadorDePago procesador;
	private final OrganizationRepositoryPort organizations;
	private final AuditTrail auditTrail;
	private final ApplicationEventPublisher eventos;

	public ProcesadorDeDebito(DebitoAutomaticoRepositoryPort debitos, IntentoDePagoRepositoryPort intentos,
			ContratacionService contratacion, ProcesadorDePago procesador, OrganizationRepositoryPort organizations,
			AuditTrail auditTrail, ApplicationEventPublisher eventos) {
		this.debitos = debitos;
		this.intentos = intentos;
		this.contratacion = contratacion;
		this.procesador = procesador;
		this.organizations = organizations;
		this.auditTrail = auditTrail;
		this.eventos = eventos;
	}

	/** El estado de la suscripcion cambio en Mercado Pago (autorizada, pausada o cancelada). */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void procesarSuscripcion(SuscripcionInformada suscripcion) {
		Optional<DebitoAutomatico> encontrado = suscripcion.referenciaExterna() != null
				? debitos.findByReferenciaForUpdate(suscripcion.referenciaExterna())
				: Optional.empty();
		if (encontrado.isEmpty() && suscripcion.preapprovalId() != null) {
			encontrado = debitos.findByPreapprovalIdForUpdate(suscripcion.preapprovalId());
		}
		if (encontrado.isEmpty()) {
			log.warn("Suscripcion de Mercado Pago sin debito: preapproval={}", suscripcion.preapprovalId());
			return;
		}
		DebitoAutomatico debito = encontrado.get();
		Instant ahora = ahora();
		String status = suscripcion.status() == null ? "" : suscripcion.status().toLowerCase(Locale.ROOT);
		switch (status) {
			case "authorized" -> {
				if (debito.autorizar(suscripcion.status(), ahora)) {
					if (!debitos.montoFijado(debito.getId(), debito.getMontoArs())) {
						debitos.guardarMonto(new DebitoAutomaticoMonto(debito, ahora));
					}
					auditar(debito, AuditEvents.DEBITO_AUTOMATICO_AUTORIZADO, Map.of(), ahora);
				}
			}
			case "paused" -> debito.pausar(suscripcion.status());
			case "cancelled" -> {
				if (debito.cancelar("Mercado Pago", null, ahora)) {
					auditar(debito, AuditEvents.DEBITO_AUTOMATICO_CANCELADO, Map.of("motivo", "Mercado Pago"), ahora);
					eventos.publishEvent(new AvisoDeDebitoAutomatico(debito.getOrganizationId(), nombreDelCentro(debito),
							AvisoDeDebitoAutomatico.Tipo.CANCELADO_POR_MERCADO_PAGO, debito.getReferencia().toString()));
				}
			}
			default -> debito.estadoMp(suscripcion.status());
		}
		debitos.saveAndFlush(debito);
	}

	/** Un cobro mensual de la suscripcion: aprobado, rechazado o devuelto. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void procesarCobro(CobroAutorizado cobro) {
		if (cobro.preapprovalId() == null || cobro.pagoId() == null) {
			log.info("Cobro autorizado sin suscripcion o todavia sin pago: cobro={}", cobro.id());
			return;
		}
		Optional<DebitoAutomatico> encontrado = debitos.findByPreapprovalIdForUpdate(cobro.preapprovalId());
		if (encontrado.isEmpty()) {
			log.warn("Cobro autorizado sin debito: cobro={} preapproval={}", cobro.id(), cobro.preapprovalId());
			return;
		}
		DebitoAutomatico debito = encontrado.get();
		Instant ahora = ahora();
		BigDecimal monto = cobro.monto() != null ? cobro.monto() : debito.getMontoArs();
		IntentoDePago intento = intentos.findByOrganizationIdAndIdempotencyKey(debito.getOrganizationId(),
				IntentoDePago.claveDeDebito(cobro.id())).orElseGet(() -> crearIntento(debito, monto, cobro.id(), ahora));
		String status = cobro.estadoPago() == null ? "" : cobro.estadoPago().toLowerCase(Locale.ROOT);
		boolean nuevo = intento.getEstado() == EstadoDeIntento.CREADO;

		if ("approved".equals(status) && nuevo && !montoValido(debito, monto)) {
			String motivo = "Mercado Pago cobro " + monto.toPlainString() + " ARS y el debito tiene fijado "
					+ debito.getMontoArs().toPlainString() + " ARS";
			intento.aRevisar(cobro.pagoId(), cobro.estadoPago(), null, motivo, ahora);
			intentos.saveAndFlush(intento);
			auditarIntento(intento, cobro, motivo, ahora);
			eventos.publishEvent(new PagoARevisar(intento.getOrganizationId(), nombreDelCentro(debito),
					intento.getReferencia(), motivo, intento.getEstado().name()));
			log.warn("Cobro del debito con monto desconocido, a revisar: debito={} cobro={} monto={}",
					debito.getReferencia(), cobro.id(), monto);
			return;
		}

		procesador.procesar(new PagoInformado(cobro.pagoId(), cobro.estadoPago(), null, monto,
				cobro.moneda() != null ? cobro.moneda() : IntentoDePago.MONEDA, intento.getReferencia()));

		if (nuevo && ("rejected".equals(status) || "cancelled".equals(status))) {
			auditar(debito, AuditEvents.DEBITO_AUTOMATICO_COBRO_RECHAZADO,
					Map.of("cobroId", cobro.id(), "monto", monto.toPlainString()), ahora);
			eventos.publishEvent(new AvisoDeDebitoAutomatico(debito.getOrganizationId(), nombreDelCentro(debito),
					AvisoDeDebitoAutomatico.Tipo.COBRO_RECHAZADO, cobro.id()));
		}
	}

	/**
	 * Si un cobro ya quedo registrado en un estado final (aprobado, rechazado, a revisar o devuelto).
	 * La conciliacion solo reprocesa los que no: nunca vistos, o vistos pendientes.
	 */
	@Transactional(readOnly = true)
	public boolean cobroResuelto(long organizationId, String cobroId) {
		return intentos.findByOrganizationIdAndIdempotencyKey(organizationId, IntentoDePago.claveDeDebito(cobroId))
				.map(i -> i.getEstado() != EstadoDeIntento.CREADO && i.getEstado() != EstadoDeIntento.PENDIENTE)
				.orElse(false);
	}

	private IntentoDePago crearIntento(DebitoAutomatico debito, BigDecimal monto, String cobroId, Instant ahora) {
		ContratacionView vista = contratacion.ver(debito.getOrganizationId());
		return intentos.saveAndFlush(IntentoDePago.deDebito(debito, vista.planCode(), vista.servicios(),
				vista.adicionales(), monto, cobroId, ahora));
	}

	/** Un monto que AKINE fijo alguna vez para el debito, o el que esta tratando de fijar (§6.3). */
	private boolean montoValido(DebitoAutomatico debito, BigDecimal monto) {
		return monto.compareTo(debito.getMontoArs()) == 0
				|| (debito.getMontoPendienteArs() != null && monto.compareTo(debito.getMontoPendienteArs()) == 0)
				|| debitos.montoFijado(debito.getId(), monto);
	}

	private String nombreDelCentro(DebitoAutomatico debito) {
		return organizations.findById(debito.getOrganizationId()).map(o -> o.getName())
				.orElse("Centro " + debito.getOrganizationId());
	}

	/** Audita un hecho del debito; lo usa tambien {@link RecalculoDeMontos}. */
	void auditar(DebitoAutomatico debito, String evento, Map<String, String> extra, Instant ahora) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("debitoId", debito.getReferencia().toString());
		detalles.put("montoArs", debito.getMontoArs().toPlainString());
		detalles.putAll(extra);
		auditTrail.record(new AuditEntry(debito.getOrganizationId(), null, null, evento,
				AuditEvents.ENTITY_DEBITO_AUTOMATICO, debito.getId(), null, debito.getEstado().name(), detalles, null,
				AuditEvents.correlationId(), ahora));
	}

	private void auditarIntento(IntentoDePago intento, CobroAutorizado cobro, String motivo, Instant ahora) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", intento.getReferencia().toString());
		detalles.put("pagoMpId", cobro.pagoId());
		detalles.put("estadoMp", String.valueOf(cobro.estadoPago()));
		detalles.put("total", intento.getTotal().toPlainString());
		detalles.put("motivo", motivo);
		auditTrail.record(new AuditEntry(intento.getOrganizationId(), null, null, AuditEvents.PAGO_A_REVISAR,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), null, intento.getEstado().name(), detalles, null,
				AuditEvents.correlationId(), ahora));
	}

	private static Instant ahora() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}
}
