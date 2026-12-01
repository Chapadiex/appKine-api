package com.akine.organization.spi;

/**
 * El plan contratado no deja dar de alta algo (28/11/2026): un tope del plan alcanzado o una
 * suscripcion que no habilita mutaciones. Base comun de las dos excepciones del gate
 * ({@link PlanGate}) para que otro modulo pueda reconocerlas sin importar el {@code domain} de
 * {@code organization} —por ejemplo, el asistente, que las traduce a un texto en vez de un 409—.
 */
public abstract class RechazoDelPlanException extends RuntimeException {

	protected RechazoDelPlanException(String message) {
		super(message);
	}

	/** {@code true}: la suscripcion esta en solo lectura; {@code false}: se alcanzo un tope del plan. */
	public abstract boolean suscripcionSuspendida();
}
