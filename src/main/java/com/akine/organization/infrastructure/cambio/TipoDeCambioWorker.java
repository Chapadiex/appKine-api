package com.akine.organization.infrastructure.cambio;

import com.akine.organization.application.ActualizadorDeTipoDeCambio;
import com.akine.organization.application.TipoDeCambioService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Trae el dolar oficial cada pocas horas (06/12/2026). Idempotente: solo deja una fila cuando el
 * valor cambio, asi que repetir o correr en dos instancias no duplica nada.
 *
 * <p><b>Nunca propaga</b>: una excepcion que escapa de un {@code @Scheduled} apaga la tarea. Si la
 * fuente no responde sigue rigiendo el ultimo tipo de cambio y se reintenta en el proximo ciclo.
 */
@Component
@ConditionalOnExpression("${akine.tipo-de-cambio.enabled:true} and ${akine.tipo-de-cambio.job:true}")
class TipoDeCambioWorker {

	private static final Logger log = LoggerFactory.getLogger(TipoDeCambioWorker.class);

	private final ActualizadorDeTipoDeCambio actualizador;

	TipoDeCambioWorker(ActualizadorDeTipoDeCambio actualizador) {
		this.actualizador = actualizador;
	}

	@Scheduled(
			fixedDelayString = "${akine.tipo-de-cambio.intervalo-ms:21600000}",
			initialDelayString = "${akine.tipo-de-cambio.demora-inicial-ms:60000}")
	public void tick() {
		try {
			TipoDeCambioService.ActualizacionDeTipoDeCambio resultado = actualizador.actualizar(null);
			if (resultado.actualizado()) {
				log.info("Tipo de cambio actualizado desde internet: {} pesos por dolar",
						resultado.vigente().arsPorUsd().toPlainString());
			}
		} catch (RuntimeException e) {
			log.warn("No se pudo traer el tipo de cambio de internet; sigue el vigente: {}", e.getMessage());
		}
	}
}
