package com.akine.organization.domain.exception;

/**
 * No se pudo hablar con Anthropic para verificar la clave (503 {@code clave-no-verificada}). No se
 * guarda nada: una clave sin verificar no se acepta.
 */
public class ClaveNoVerificadaException extends RuntimeException {

	public ClaveNoVerificadaException(String motivo) {
		super(motivo);
	}
}
