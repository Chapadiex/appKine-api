package com.akine.identity.spi;

/**
 * El documento no coincide, o falta: 400 {@code portal-documento-no-coincide}. El mensaje no
 * distingue el motivo, para no servir de oraculo sobre el padron.
 */
public class IdentidadDelPacienteNoVerificadaException extends RuntimeException {

	public IdentidadDelPacienteNoVerificadaException() {
		super("El documento no coincide con el que tiene cargado el centro.");
	}
}
