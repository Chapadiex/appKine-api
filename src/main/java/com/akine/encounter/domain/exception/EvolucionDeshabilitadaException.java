package com.akine.encounter.domain.exception;

/**
 * Las sugerencias de evolucion no estan disponibles: el centro las tiene apagadas, o el despliegue
 * no tiene biblioteca. Responde 404: para ese centro la operacion no existe.
 */
public class EvolucionDeshabilitadaException extends RuntimeException {

	public EvolucionDeshabilitadaException() {
		super("Las sugerencias de evolucion no estan disponibles");
	}
}
