package com.akine.organization.domain.exception;

/** El centro tiene un intento de pago CREADO o PENDIENTE: activar podria cobrar dos veces el mismo mes. 409 {@code pago-en-curso} (01/12/2026, docs/diseno/AKINE-debito-automatico.md). */
public class PagoEnCursoException extends RuntimeException {

	public PagoEnCursoException() {
		super("Hay un pago por período sin terminar. Esperá a que se acredite o venza antes de activar el pago automático.");
	}
}
