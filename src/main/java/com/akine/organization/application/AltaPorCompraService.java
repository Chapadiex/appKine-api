package com.akine.organization.application;

import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.spi.PagoARevisar;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lado {@code organization} del alta de un centro comprado desde la landing (28/11/2026, tramo B
 * §3.3, §9.3 y §9.10). Ver {@link AltaPorCompra}.
 *
 * <p>El punto de serializacion es el mismo que el del procesador: el intento con
 * {@code SELECT ... FOR UPDATE}. Un alta que llega tarde (aviso repetido, relanzamiento de la
 * consulta publica, reintento de la plataforma) espera ese lock y relee la compra LISTA.
 */
@Service
public class AltaPorCompraService implements AltaPorCompra {

	private static final Logger log = LoggerFactory.getLogger(AltaPorCompraService.class);

	private static final String APROBADO_EN_MP = "approved";

	private final IntentoDePagoRepositoryPort intentos;
	private final CompraDirectaRepositoryPort compras;
	private final SubscriptionRepositoryPort subscriptions;
	private final CobroDeSuscripcionService cobros;
	private final AuditTrail auditTrail;
	private final ApplicationEventPublisher eventos;

	public AltaPorCompraService(IntentoDePagoRepositoryPort intentos, CompraDirectaRepositoryPort compras,
			SubscriptionRepositoryPort subscriptions, CobroDeSuscripcionService cobros, AuditTrail auditTrail,
			ApplicationEventPublisher eventos) {
		this.intentos = intentos;
		this.compras = compras;
		this.subscriptions = subscriptions;
		this.cobros = cobros;
		this.auditTrail = auditTrail;
		this.eventos = eventos;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Preparacion preparar(UUID referencia) {
		IntentoDePago intento = tomar(referencia);
		CompraDirecta compra = compraDe(intento);
		if (compra.getEstado() == EstadoDeCompra.LISTA) {
			return Preparacion.lista(compra.getOrganizationId());
		}
		String motivo = motivoParaNoCrear(intento, compra);
		if (motivo != null) {
			return Preparacion.noApta(motivo);
		}
		return new Preparacion(Decision.APTA, null, null, compra.getNombreCentro(), compra.getZonaHoraria(),
				intento.getPlanCode(), intento.getServicios(), intento.getAdicionales(), compra.getEmail());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void acreditar(UUID referencia, long organizationId) {
		IntentoDePago intento = tomar(referencia);
		CompraDirecta compra = compraDe(intento);
		Subscription subscription = subscriptions.findByOrganizationId(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		// La cuenta del sistema firma el cobro: es creado_por del intento COMPRA (tramo B §9.1).
		CobroDeSuscripcionService.CobroView cobro = cobros.registrarPorPago(organizationId, intento.getMeses(),
				intento.getTotal(), intento.getTotalUsd(), intento.getId(), intento.getCreadoPor());
		intento.acreditado(organizationId, subscription.getId(), cobro.id(), ahora);
		intentos.saveAndFlush(intento);
		compra.lista(organizationId);
		compras.saveAndFlush(compra);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", referencia.toString());
		detalles.put("cobroId", String.valueOf(cobro.id()));
		detalles.put("pagoMpId", String.valueOf(intento.getPagoMpId()));
		detalles.put("total", intento.getTotal().toPlainString());
		auditTrail.record(new AuditEntry(organizationId, null, intento.getCreadoPor(),
				AuditEvents.COMPRA_DIRECTA_ACREDITADA, AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(),
				EstadoDeCompra.PROVISIONANDO.name(), EstadoDeCompra.LISTA.name(), detalles, null,
				AuditEvents.correlationId(), ahora));
		log.info("Compra directa acreditada: intento={} organizationId={} cobro={}", referencia, organizationId,
				cobro.id());
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
	public void marcarARevisar(UUID referencia, String motivo) {
		IntentoDePago intento = tomar(referencia);
		CompraDirecta compra = compraDe(intento);
		EstadoDeCompra antes = compra.getEstado();
		if (antes == EstadoDeCompra.LISTA || antes == EstadoDeCompra.CERRADA) {
			return;
		}
		if (antes == EstadoDeCompra.A_REVISAR && compra.getCausaRevision() != CausaDeRevision.ALTA_FALLIDA) {
			// A revisar por otra causa (otro monto, segundo pago): el alta no la cambia ni la vuelve
			// reintentable, y la plataforma ya tuvo su aviso.
			return;
		}
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		compra.aRevisar(CausaDeRevision.ALTA_FALLIDA, motivo);
		compras.saveAndFlush(compra);
		if (intento.getOrganizationId() == null && (intento.getEstado() == EstadoDeIntento.APROBADO
				|| intento.getEstado() == EstadoDeIntento.A_REVISAR)) {
			intento.altaARevisar(motivo, ahora);
			intentos.saveAndFlush(intento);
		}
		if (antes == EstadoDeCompra.A_REVISAR) {
			// Ya estaba a revisar: la plataforma ya tuvo su aviso; un reintento que vuelve a fallar
			// le responde a quien reintento y no repite el correo.
			return;
		}
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", referencia.toString());
		detalles.put("motivo", compra.getMotivo());
		auditTrail.record(new AuditEntry(null, null, intento.getCreadoPor(), AuditEvents.COMPRA_DIRECTA_A_REVISAR,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), antes.name(), EstadoDeCompra.A_REVISAR.name(),
				detalles, null, AuditEvents.correlationId(), ahora));
		eventos.publishEvent(new PagoARevisar(null, compra.getNombreCentro() + " (compra directa)",
				referencia, compra.getMotivo(), intento.getEstado().name()));
		log.warn("Compra directa a revisar: intento={} motivo={}", referencia, compra.getMotivo());
	}

	@Override
	@Transactional(readOnly = true)
	public void exigirReintentable(UUID referencia) {
		IntentoDePago intento = intentos.findCompraByReferencia(referencia).orElse(null);
		if (intento == null) {
			if (!intentos.existsByReferencia(referencia)) {
				throw new IntentoDePagoNotFoundException("No existe el intento de pago " + referencia);
			}
			throw new CompraNoReintentableException(
					"No es una compra directa: el cobro de un centro se registra con Registrar el cobro");
		}
		CompraDirecta compra = compraDe(intento);
		switch (compra.getEstado()) {
			case CERRADA -> throw new CompraNoReintentableException("La compra ya se cerro sin cobro");
			case ESPERANDO_PAGO -> throw new CompraNoReintentableException("La compra todavia no tiene un pago aprobado");
			default -> {
				if (!compra.admiteReintento() && compra.getEstado() != EstadoDeCompra.LISTA) {
					throw new CompraNoReintentableException(NO_REINTENTABLE + " (" + compra.getCausaRevision() + ")");
				}
			}
		}
	}

	static final String NO_REINTENTABLE =
			"Este pago no se puede reintentar; resolvelo sin cobro o revisalo en Mercado Pago";

	/**
	 * Por que no corresponde crear el centro, o {@code null} si corresponde: tiene que haber un pago
	 * aprobado en Mercado Pago que no se haya devuelto, la compra no puede estar cerrada y, si esta a
	 * revisar, tiene que ser porque el alta fallo (nunca por otro monto o un segundo pago).
	 */
	private static String motivoParaNoCrear(IntentoDePago intento, CompraDirecta compra) {
		if (compra.getEstado() == EstadoDeCompra.CERRADA) {
			return "La compra esta cerrada sin cobro";
		}
		if (compra.getEstado() == EstadoDeCompra.ESPERANDO_PAGO || !compra.admiteReintento()) {
			return "La compra no admite el alta (" + compra.getEstado() + ", " + compra.getCausaRevision() + ")";
		}
		boolean aprobado = intento.getEstado() == EstadoDeIntento.APROBADO
				|| intento.getEstado() == EstadoDeIntento.A_REVISAR;
		if (!aprobado || intento.getPagoMpId() == null || !APROBADO_EN_MP.equalsIgnoreCase(intento.getEstadoMp())) {
			return "El pago ya no esta aprobado (" + intento.getEstado() + ", Mercado Pago: "
					+ intento.getEstadoMp() + "): no se crea el centro";
		}
		return null;
	}

	private IntentoDePago tomar(UUID referencia) {
		IntentoDePago intento = intentos.findByReferenciaForUpdate(referencia)
				.orElseThrow(() -> new IntentoDePagoNotFoundException("No existe el intento de pago " + referencia));
		if (!intento.esCompra()) {
			throw new CompraNoReintentableException("No es una compra directa");
		}
		return intento;
	}

	private CompraDirecta compraDe(IntentoDePago intento) {
		return compras.findByIntentoId(intento.getId())
				.orElseThrow(() -> new IllegalStateException("Intento de compra sin compra: " + intento.getReferencia()));
	}
}
