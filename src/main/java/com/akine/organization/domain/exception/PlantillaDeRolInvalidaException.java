package com.akine.organization.domain.exception;

import java.util.List;

/**
 * La seleccion de la plantilla de un rol no se puede guardar: un permiso que no se configura
 * para ese rol, o uno marcado sin el que necesita. Sale como 400 {@code validation-error} con la
 * lista de problemas en palabras de la pantalla.
 */
public class PlantillaDeRolInvalidaException extends RuntimeException {

	private final List<String> problemas;

	public PlantillaDeRolInvalidaException(List<String> problemas) {
		super(String.join(". ", problemas));
		this.problemas = List.copyOf(problemas);
	}

	public List<String> getProblemas() {
		return problemas;
	}
}
