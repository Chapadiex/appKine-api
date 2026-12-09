package com.akine.assistant.domain.exception;

/** El modelo que interpreta las preguntas no responde o se vencio el plazo. */
public class ModeloNoDisponibleException extends RuntimeException {

	static final String MENSAJE = "El asistente no esta disponible en este momento.";

	public ModeloNoDisponibleException() {
		super(MENSAJE);
	}

	public ModeloNoDisponibleException(Throwable causa) {
		super(MENSAJE, causa);
	}

	/** Para las que dicen otra cosa al usuario. */
	protected ModeloNoDisponibleException(String mensaje, Throwable causa) {
		super(mensaje, causa);
	}
}
