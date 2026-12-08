package com.akine.billing.domain.exception;

/** El comprobante no existe, o es de otra sede u otro tenant (404). */
public class ComprobanteFiscalNotAccessibleException extends RuntimeException {

	public ComprobanteFiscalNotAccessibleException(long comprobanteId) {
		super("El comprobante " + comprobanteId + " no existe o no es accesible");
	}
}
