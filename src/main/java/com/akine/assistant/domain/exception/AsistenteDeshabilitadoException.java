package com.akine.assistant.domain.exception;

/** El centro tiene apagado el asistente de datos (funcion de IA {@code ASISTENTE}): 409. */
public class AsistenteDeshabilitadoException extends RuntimeException {

	public AsistenteDeshabilitadoException() {
		super("El asistente de datos esta apagado: lo apago el centro (Organizacion, Inteligencia artificial).");
	}
}
