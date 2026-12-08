package com.akine.billing.domain.exception;

/** La nota de credito cancela la factura de un cobro anulado; este cobro sigue vigente (409). */
public class CobroNoAnuladoException extends RuntimeException {

	public CobroNoAnuladoException(long cobroId) {
		super("El cobro " + cobroId + " esta vigente: la nota de credito se emite al anularlo");
	}
}
