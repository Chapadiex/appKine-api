package com.akine.organization.domain.exception;

/**
 * La plataforma quiso registrar el cobro de un intento A_REVISAR cuyo pago Mercado Pago ya informo
 * devuelto o con contracargo (409): la plata no esta, se resuelve sin cobro.
 */
public class PagoDevueltoEnMercadoPagoException extends RuntimeException {

	public PagoDevueltoEnMercadoPagoException(String pagoMpId, String estadoMp) {
		super("Mercado Pago informo el pago " + pagoMpId + " como " + estadoMp
				+ ": no se registra el cobro. Resolvelo sin cobro.");
	}
}
