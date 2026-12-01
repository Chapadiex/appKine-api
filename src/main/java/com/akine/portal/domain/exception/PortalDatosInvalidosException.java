package com.akine.portal.domain.exception;

/** Datos que el portal rechaza antes de tocar nada: 400 {@code validation-error}. */
public class PortalDatosInvalidosException extends RuntimeException {

	public PortalDatosInvalidosException(String message) {
		super(message);
	}
}
