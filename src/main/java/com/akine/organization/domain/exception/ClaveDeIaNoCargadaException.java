package com.akine.organization.domain.exception;

/** El centro con IA propia todavia no cargo su clave (409 {@code conflict}). */
public class ClaveDeIaNoCargadaException extends RuntimeException {

	public ClaveDeIaNoCargadaException() {
		super("El centro todavía no cargó su clave de Anthropic.");
	}
}
