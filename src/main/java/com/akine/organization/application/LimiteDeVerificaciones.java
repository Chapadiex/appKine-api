package com.akine.organization.application;

import com.akine.organization.domain.exception.DemasiadasVerificacionesException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Ventana deslizante de verificaciones de clave por centro, en memoria: con una instancia alcanza. */
final class LimiteDeVerificaciones {

	/** Alcanza para corregir un error de copiado, no para probar claves. */
	static final int VERIFICACIONES_POR_VENTANA = 6;
	static final Duration VENTANA = Duration.ofMinutes(10);

	private final Map<Long, Deque<Instant>> verificaciones = new ConcurrentHashMap<>();

	void contar(long organizationId, Instant ahora) {
		Deque<Instant> recientes = verificaciones.computeIfAbsent(organizationId, id -> new ArrayDeque<>());
		synchronized (recientes) {
			while (!recientes.isEmpty() && recientes.peekFirst().isBefore(ahora.minus(VENTANA))) {
				recientes.pollFirst();
			}
			if (recientes.size() >= VERIFICACIONES_POR_VENTANA) {
				throw new DemasiadasVerificacionesException();
			}
			recientes.addLast(ahora);
		}
	}
}
