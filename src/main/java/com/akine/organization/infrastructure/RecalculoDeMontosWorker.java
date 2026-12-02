package com.akine.organization.infrastructure;

import com.akine.organization.application.RecalculoDeMontos;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Dispara el mantenimiento del debito automatico cada
 * {@code akine.pago.debito.recalculo.fixed-delay-ms} (una hora por defecto). El QUE vive en
 * {@link RecalculoDeMontos}; esta clase solo decide CUANDO, como {@code VencimientoDePasesWorker}.
 *
 * <p><b>Nunca propaga</b>: una excepcion que escapa de un {@code @Scheduled} apaga la tarea en silencio.
 */
@Component
@ConditionalOnProperty(name = "akine.pago.mercadopago.enabled", havingValue = "true")
public class RecalculoDeMontosWorker {

	private static final Logger log = LoggerFactory.getLogger(RecalculoDeMontosWorker.class);

	static final int LOTE = 500;

	private final RecalculoDeMontos recalculo;

	public RecalculoDeMontosWorker(RecalculoDeMontos recalculo) {
		this.recalculo = recalculo;
	}

	@Scheduled(
			fixedDelayString = "${akine.pago.debito.recalculo.fixed-delay-ms:3600000}",
			initialDelayString = "${akine.pago.debito.recalculo.initial-delay-ms:180000}")
	public void tick() {
		try {
			int cambiados = recalculo.recalcular(LOTE, Instant.now());
			if (cambiados > 0) {
				log.info("Mantenimiento del debito automatico: {} debitos cambiaron", cambiados);
			}
		} catch (RuntimeException e) {
			log.error("El mantenimiento del debito automatico fallo; se reintenta en el proximo ciclo", e);
		}
	}
}
