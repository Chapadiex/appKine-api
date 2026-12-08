package com.akine.organization.infrastructure;

import com.akine.organization.application.SincronizacionDeCostoOficial;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cada hora sincroniza el costo oficial de Anthropic; sin Admin key la sincronizacion no hace nada. */
@Component
@ConditionalOnProperty(name = "akine.ia.costo-oficial.enabled", havingValue = "true", matchIfMissing = true)
class CostoOficialDeIaWorker {

	private final SincronizacionDeCostoOficial sincronizacion;

	CostoOficialDeIaWorker(SincronizacionDeCostoOficial sincronizacion) {
		this.sincronizacion = sincronizacion;
	}

	@Scheduled(
			fixedDelayString = "${akine.ia.costo-oficial.fixed-delay-ms:3600000}",
			initialDelayString = "${akine.ia.costo-oficial.initial-delay-ms:180000}")
	public void tick() {
		sincronizacion.sincronizar(); // nunca lanza
	}
}
