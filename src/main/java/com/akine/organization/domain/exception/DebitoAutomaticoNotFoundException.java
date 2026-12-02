package com.akine.organization.domain.exception;

/**
 * El centro no tiene debito automatico, o el debito automatico esta apagado en este despliegue
 * ({@code akine.pago.debito.enabled}): 404 en los dos casos (01/12/2026).
 */
public class DebitoAutomaticoNotFoundException extends RuntimeException {

	public DebitoAutomaticoNotFoundException(String message) {
		super(message);
	}
}
