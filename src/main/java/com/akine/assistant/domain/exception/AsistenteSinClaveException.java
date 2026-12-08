package com.akine.assistant.domain.exception;

/** Se eligio Claude y el centro no cargo una clave de Anthropic utilizable (409 {@code asistente-sin-clave}). */
public class AsistenteSinClaveException extends RuntimeException {

	public AsistenteSinClaveException() {
		super("Para usar Claude, primero cargá la clave de API de Anthropic del centro.");
	}
}
