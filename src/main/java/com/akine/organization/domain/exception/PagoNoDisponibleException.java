package com.akine.organization.domain.exception;

/**
 * Mercado Pago no respondio o respondio algo que no se entiende (spec §6.1). 502
 * {@code pago-no-disponible}. El mensaje es para el log y para el detalle del intento: nunca lleva
 * el access token ni datos del pagador.
 */
public class PagoNoDisponibleException extends RuntimeException {

	public PagoNoDisponibleException(String message) {
		super(message);
	}

	public PagoNoDisponibleException(String message, Throwable cause) {
		super(message, cause);
	}
}
