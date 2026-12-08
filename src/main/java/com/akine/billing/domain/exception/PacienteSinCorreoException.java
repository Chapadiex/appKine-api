package com.akine.billing.domain.exception;

/** Se pide reenviar un comprobante y el paciente no tiene correo cargado (409). */
public class PacienteSinCorreoException extends RuntimeException {

	public PacienteSinCorreoException() {
		super("El paciente no tiene correo cargado: agregalo en su ficha para poder enviarle el comprobante");
	}
}
