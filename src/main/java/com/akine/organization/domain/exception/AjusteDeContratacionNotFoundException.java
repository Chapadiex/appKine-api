package com.akine.organization.domain.exception;

/** El centro no tiene cambio programado, o el cargo no existe o ya no esta pendiente (404). */
public class AjusteDeContratacionNotFoundException extends RuntimeException {

	public AjusteDeContratacionNotFoundException(String mensaje) {
		super(mensaje);
	}
}
