package com.akine.organization.domain.exception;

/**
 * El intento de pago no existe, es de otro centro, o el pago en linea esta apagado en este
 * despliegue ({@code akine.pago.mercadopago.enabled}): en los tres casos 404, igual que las
 * funciones de IA apagadas.
 */
public class IntentoDePagoNotFoundException extends RuntimeException {

	public IntentoDePagoNotFoundException(String message) {
		super(message);
	}
}
