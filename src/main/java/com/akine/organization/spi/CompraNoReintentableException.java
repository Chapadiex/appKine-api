package com.akine.organization.spi;

/**
 * La plataforma pidio reintentar el alta de una compra que no lo admite (409): no es una compra
 * directa, ya se cerro sin cobro o todavia no tiene un pago aprobado. Vive en el {@code spi}
 * porque la lanza {@link AltaPorCompra} y la ve quien la llama.
 */
public class CompraNoReintentableException extends RuntimeException {

	public CompraNoReintentableException(String detalle) {
		super(detalle);
	}
}
