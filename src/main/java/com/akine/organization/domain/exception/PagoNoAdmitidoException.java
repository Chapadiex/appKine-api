package com.akine.organization.domain.exception;

import com.akine.organization.domain.SubscriptionStatus;

/**
 * No se crea un intento de pago sobre una suscripcion SUSPENDIDA o CANCELADA guardada: la
 * plataforma la freno a proposito y la plata no tiene que entrar (spec §7). 409 {@code pago-no-admitido}.
 */
public class PagoNoAdmitidoException extends RuntimeException {

	private final SubscriptionStatus status;

	public PagoNoAdmitidoException(SubscriptionStatus status) {
		super("La suscripcion esta " + status + ": el pago en linea no esta admitido. Comunicate con AKINE.");
		this.status = status;
	}

	public SubscriptionStatus getStatus() {
		return status;
	}
}
