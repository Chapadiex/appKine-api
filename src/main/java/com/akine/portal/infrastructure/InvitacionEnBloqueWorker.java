package com.akine.portal.infrastructure;

import com.akine.portal.application.InvitacionEnBloqueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Avanza las invitaciones en bloque. <b>Nunca propaga</b>: una excepcion que escapa de un
 * {@code @Scheduled} ensucia el log sin reintento ordenado; se loguea y sigue en el proximo tick.
 */
@Component
class InvitacionEnBloqueWorker {

	private static final Logger log = LoggerFactory.getLogger(InvitacionEnBloqueWorker.class);
	private static final int TANDAS_POR_TICK = 20;

	private final InvitacionEnBloqueService servicio;

	InvitacionEnBloqueWorker(InvitacionEnBloqueService servicio) {
		this.servicio = servicio;
	}

	@Scheduled(
			fixedDelayString = "${akine.portal.invitacion-en-bloque.fixed-delay-ms:30000}",
			initialDelayString = "${akine.portal.invitacion-en-bloque.initial-delay-ms:60000}")
	public void tick() {
		try {
			for (int i = 0; i < TANDAS_POR_TICK && servicio.procesarUnaTanda(); i++) {
				// cada vuelta es una tanda en su propia transaccion
			}
		} catch (RuntimeException e) {
			log.error("La invitacion en bloque del portal fallo; se reintenta en el proximo ciclo", e);
		}
	}
}
