package com.akine.organization.application;

import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.DebitoAutomaticoMonto;
import com.akine.organization.domain.EstadoDeDebito;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.port.DebitoAutomaticoRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El mantenimiento del debito automatico que corre cada hora (01/12/2026, diseno §5.5):
 *
 * <ol>
 *   <li>reintenta las cancelaciones pendientes y cancela el debito de un centro que la plataforma
 *       freno (cubre un listener que no corrio);</li>
 *   <li>vence los PENDIENTE de mas de 24 h, cancelandolos tambien en Mercado Pago;</li>
 *   <li>recotiza un mes de la contratacion vigente de cada AUTORIZADO o PAUSADO y, si el monto
 *       cambio, lo fija en Mercado Pago. Asi toma tipos de cambio, precios y cambios de plan con
 *       vigencia futura cuando entran en vigencia.</li>
 * </ol>
 *
 * <p>Cada debito en su transaccion corta y la llamada a Mercado Pago fuera de ella. Un debito que
 * falla no corta la vuelta: queda el monto pendiente (o la cancelacion) y se reintenta en la proxima.
 */
@Service
public class RecalculoDeMontos {

	private static final Logger log = LoggerFactory.getLogger(RecalculoDeMontos.class);

	private final DebitoAutomaticoRepositoryPort debitos;
	private final SubscriptionRepositoryPort subscriptions;
	private final ContratacionService contratacion;
	private final CotizadorDeSuscripcion cotizador;
	private final PasarelaDePago pasarela;
	private final DebitoAutomaticoService servicio;
	private final ProcesadorDeDebito procesador;
	private final TransactionTemplate tx;

	public RecalculoDeMontos(DebitoAutomaticoRepositoryPort debitos, SubscriptionRepositoryPort subscriptions,
			ContratacionService contratacion, CotizadorDeSuscripcion cotizador, PasarelaDePago pasarela,
			DebitoAutomaticoService servicio, ProcesadorDeDebito procesador, PlatformTransactionManager transactionManager) {
		this.debitos = debitos;
		this.subscriptions = subscriptions;
		this.contratacion = contratacion;
		this.cotizador = cotizador;
		this.pasarela = pasarela;
		this.servicio = servicio;
		this.procesador = procesador;
		this.tx = new TransactionTemplate(transactionManager);
	}

	/** Una vuelta; devuelve cuantos debitos cambiaron de monto o de estado. Nunca propaga. */
	public int recalcular(int lote, Instant ahora) {
		// Sin pago en linea no hay nada que mantener. Con el alta apagada se siguen venciendo pendientes y
		// reintentando cancelaciones; lo que se frena es el recalculo de montos (diseno §6.5).
		if (!pasarela.habilitada()) {
			return 0;
		}
		boolean recalcularMontos = servicio.altaHabilitada();
		int cambiados = 0;
		for (DebitoAutomatico pendiente : debitos.pendientesCreadosAntesDe(
				ahora.minus(DebitoAutomatico.VIGENCIA_PENDIENTE), lote)) {
			cambiados += seguro(pendiente, () -> vencer(pendiente));
		}
		for (DebitoAutomatico debito : debitos.paraRecalcular(lote)) {
			cambiados += seguro(debito, () -> mantener(debito, ahora, recalcularMontos));
		}
		return cambiados;
	}

	/**
	 * Un PENDIENTE de mas de 24 h. Antes de cancelarlo se pregunta a Mercado Pago: si el centro lo
	 * autorizo y el aviso se perdio, se aplica la autorizacion en vez de cancelar un debito que cobra.
	 */
	private int vencer(DebitoAutomatico debito) {
		if (debito.getPreapprovalId() != null) {
			var informada = pasarela.consultarSuscripcion(debito.getPreapprovalId());
			if (informada.isPresent() && !"pending".equalsIgnoreCase(informada.get().status())) {
				procesador.procesarSuscripcion(informada.get());
				return 1;
			}
			servicio.cancelarEnMercadoPago(debito.getPreapprovalId());
		}
		return enTransaccion(debito.getId(), d -> d.getEstado() == EstadoDeDebito.PENDIENTE
				&& d.cancelar("no autorizado en 24 h", null, ahora()));
	}

	private int mantener(DebitoAutomatico debito, Instant ahora, boolean recalcularMontos) {
		if (debito.isCancelacionPendiente() || centroFrenado(debito.getOrganizationId())) {
			servicio.cancelarPorEstadoDelCentro(debito.getOrganizationId());
			return 1;
		}
		int conciliados = conciliar(debito);
		if (!recalcularMontos) {
			return conciliados;
		}
		ContratacionView vista = contratacion.ver(debito.getOrganizationId());
		Cotizacion cotizacion;
		try {
			cotizacion = cotizador.cotizar(vista.planCode(), vista.servicios(), vista.adicionales(), 1, ahora);
		} catch (PrecioNoDefinidoException sinPrecio) {
			log.warn("Debito sin precio vigente para recotizar; no se toca el monto: debito={}", debito.getReferencia());
			return 0;
		}
		if (cotizacion.totalArs().compareTo(debito.getMontoArs()) == 0 && debito.getMontoPendienteArs() == null) {
			return 0;
		}
		// El monto queda pendiente ANTES de pedirlo: si Mercado Pago lo aplica y la confirmacion local se
		// pierde, un cobro con ese monto igual es valido.
		enTransaccion(debito.getId(), d -> {
			d.marcarMontoPendiente(cotizacion.totalArs(), ahora);
			return true;
		});
		try {
			pasarela.cambiarMonto(debito.getPreapprovalId(), cotizacion.totalArs());
		} catch (RuntimeException falla) {
			log.warn("Mercado Pago no fijo el monto nuevo; queda pendiente: debito={} monto={} motivo={}",
					debito.getReferencia(), cotizacion.totalArs(), falla.getMessage());
			return 0;
		}
		return enTransaccion(debito.getId(), d -> {
			d.fijarMonto(cotizacion.totalArs(), cotizacion.totalUsd(), cotizacion.arsPorUsd());
			debitos.saveAndFlush(d); // antes del historial: la fila del monto necesita el id
			debitos.guardarMonto(new DebitoAutomaticoMonto(d, ahora));
			procesador.auditar(d, AuditEvents.DEBITO_AUTOMATICO_MONTO_CAMBIADO,
					Map.of("arsPorUsd", d.getArsPorUsd().toPlainString()), ahora);
			return true;
		});
	}

	/**
	 * Conciliacion con Mercado Pago: registra los cobros de la suscripcion cuyo aviso nunca llego (o
	 * llego pendiente). Cada cobro pasa por {@link ProcesadorDeDebito#procesarCobro}, idempotente por
	 * la clave {@code debito:<cobro>}. Una falla no frena el recalculo del monto.
	 */
	private int conciliar(DebitoAutomatico debito) {
		if (debito.getPreapprovalId() == null) {
			return 0;
		}
		int registrados = 0;
		try {
			for (var cobro : pasarela.buscarCobrosAutorizados(debito.getPreapprovalId())) {
				if (cobro.pagoId() == null || procesador.cobroResuelto(debito.getOrganizationId(), cobro.id())) {
					continue;
				}
				procesador.procesarCobro(cobro);
				registrados++;
				log.info("Cobro del debito conciliado sin aviso: debito={} cobro={}", debito.getReferencia(), cobro.id());
			}
		} catch (RuntimeException falla) {
			log.warn("No se pudo conciliar el debito; se reintenta en la proxima vuelta: debito={} motivo={}",
					debito.getReferencia(), falla.getMessage());
		}
		return registrados;
	}

	private boolean centroFrenado(long organizationId) {
		SubscriptionStatus estado = subscriptions.findByOrganizationId(organizationId).map(Subscription::getStatus)
				.orElse(SubscriptionStatus.CANCELADA);
		return estado == SubscriptionStatus.SUSPENDIDA || estado == SubscriptionStatus.CANCELADA;
	}

	private interface Cambio {
		boolean aplicar(DebitoAutomatico debito);
	}

	private int enTransaccion(long debitoId, Cambio cambio) {
		Boolean hecho = tx.execute(estado -> debitos.findById(debitoId).map(d -> {
			boolean aplicado = cambio.aplicar(d);
			if (aplicado) {
				debitos.saveAndFlush(d);
			}
			return aplicado;
		}).orElse(false));
		return Boolean.TRUE.equals(hecho) ? 1 : 0;
	}

	private int seguro(DebitoAutomatico debito, IntSupplier paso) {
		try {
			return paso.getAsInt();
		} catch (RuntimeException falla) {
			log.warn("No se pudo mantener el debito; se reintenta en la proxima vuelta: debito={} motivo={}",
					debito.getReferencia(), falla.getMessage());
			return 0;
		}
	}

	private static Instant ahora() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}
}
