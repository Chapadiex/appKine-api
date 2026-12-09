package com.akine.organization.domain.port;

import java.time.Duration;
import java.time.Instant;

/** {@code ia_tarea_lock}: lease por nombre para que una tarea corra en un solo nodo a la vez. */
public interface IaTareaLockPort {

	/**
	 * Toma el lease si nadie lo tiene vigente (o si ya era de este nodo).
	 *
	 * @return {@code true} si lo tomo
	 */
	boolean tomar(String nombre, String nodo, Instant ahora, Duration duracion);

	/** Lo libera si es de este nodo. */
	void soltar(String nombre, String nodo);
}
