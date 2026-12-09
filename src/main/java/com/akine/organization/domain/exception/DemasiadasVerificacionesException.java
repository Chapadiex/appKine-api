package com.akine.organization.domain.exception;

/** El centro probo demasiadas claves seguidas (429 {@code rate-limited}). */
public class DemasiadasVerificacionesException extends RuntimeException {

	public DemasiadasVerificacionesException() {
		super("Probaste varias claves seguidas. Esperá unos minutos y volvé a intentar.");
	}
}
