package com.akine.organization.infrastructure;

import com.akine.organization.application.AjustesDeContratacionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Aplica cada hora los cambios de contratacion programados cuya fecha llego (01/12/2026).
 *
 * <p><b>Nunca propaga</b>: una excepcion que escapa de un {@code @Scheduled} apaga la tarea.
 */
@Component
@ConditionalOnProperty(name = "akine.contratacion.programada.enabled", havingValue = "true", matchIfMissing = true)
class CambiosProgramadosWorker {

	private static final Logger log = LoggerFactory.getLogger(CambiosProgramadosWorker.class);

	private final AjustesDeContratacionService ajustes;

	CambiosProgramadosWorker(AjustesDeContratacionService ajustes) {
		this.ajustes = ajustes;
	}

	@Scheduled(
			fixedDelayString = "${akine.contratacion.programada.fixed-delay-ms:3600000}",
			initialDelayString = "${akine.contratacion.programada.initial-delay-ms:120000}")
	public void tick() {
		try {
			int aplicados = ajustes.aplicarVencidos(Instant.now());
			if (aplicados > 0) {
				log.info("Cambios de contratacion programados aplicados: {}", aplicados);
			}
		} catch (RuntimeException e) {
			log.error("El tick de cambios programados fallo; se reintenta en el proximo ciclo", e);
		}
	}
}
