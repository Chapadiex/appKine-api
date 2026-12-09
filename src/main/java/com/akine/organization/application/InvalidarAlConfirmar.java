package com.akine.organization.application;

import com.akine.platform.spi.tenant.InvalidacionDeTenants;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Descarta la resolucion cacheada de un subdominio cuando la transaccion que cambio el tenant ya
 * commiteo.
 *
 * <p>Despues del commit y no antes: si se invalidara antes, un request concurrente podria volver a
 * cachear el dato viejo entre la invalidacion y el commit, y quedaria vivo hasta el TTL. Sin
 * transaccion activa (un test, un job) se invalida en el acto.
 */
final class InvalidarAlConfirmar {

	private InvalidarAlConfirmar() {
		// Utilidad.
	}

	static void registrar(InvalidacionDeTenants invalidacion, String slug) {
		if (slug == null) {
			return;
		}
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			invalidacion.invalidar(slug);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				invalidacion.invalidar(slug);
			}
		});
	}
}
