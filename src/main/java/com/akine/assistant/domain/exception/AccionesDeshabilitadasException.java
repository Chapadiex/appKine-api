package com.akine.assistant.domain.exception;

/** El centro apago el asistente, y con el sus acciones: 409. */
public class AccionesDeshabilitadasException extends RuntimeException {

	public AccionesDeshabilitadasException() {
		super("Las acciones del asistente estan apagadas en este centro.");
	}
}
