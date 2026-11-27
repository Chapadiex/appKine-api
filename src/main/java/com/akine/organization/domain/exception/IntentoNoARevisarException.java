package com.akine.organization.domain.exception;

import com.akine.organization.domain.EstadoDeIntento;

/** La plataforma quiso resolver un intento que ya no esta A_REVISAR (409). */
public class IntentoNoARevisarException extends RuntimeException {

	public IntentoNoARevisarException(EstadoDeIntento estado) {
		super("El pago ya no esta a revisar: esta " + estado);
	}
}
