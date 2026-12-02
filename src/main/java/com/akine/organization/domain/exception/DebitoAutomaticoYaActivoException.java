package com.akine.organization.domain.exception;

/** El centro ya tiene un debito vivo: 409 {@code debito-automatico-ya-activo} (01/12/2026, docs/diseno/AKINE-debito-automatico.md). */
public class DebitoAutomaticoYaActivoException extends RuntimeException {

	public DebitoAutomaticoYaActivoException() {
		super("El centro ya tiene un pago automático activo o esperando la autorización en Mercado Pago.");
	}
}
