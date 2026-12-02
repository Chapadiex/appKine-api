package com.akine.organization.domain.exception;

/** Solo se anula el ultimo cobro vigente y cargado a mano (409). */
public class CobroNoAnulableException extends RuntimeException {

	public CobroNoAnulableException(String motivo) {
		super(motivo);
	}
}
