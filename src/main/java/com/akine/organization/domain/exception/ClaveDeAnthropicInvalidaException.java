package com.akine.organization.domain.exception;

/**
 * La clave no tiene la forma de una clave de API de Anthropic, o Anthropic la rechazo (400
 * {@code validation-error}). El mensaje nunca incluye la clave.
 */
public class ClaveDeAnthropicInvalidaException extends RuntimeException {

	public ClaveDeAnthropicInvalidaException(String motivo) {
		super(motivo);
	}
}
