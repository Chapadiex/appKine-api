package com.akine.organization.domain.exception;

/** El centro tiene el debito AUTORIZADO y pide pagar por periodo: 409 {@code debito-automatico-activo} (01/12/2026, docs/diseno/AKINE-debito-automatico.md). */
public class DebitoAutomaticoActivoException extends RuntimeException {

	public DebitoAutomaticoActivoException() {
		super("Con el pago automático activo no hace falta pagar por período. Para pagar varios meses juntos, cancelá primero el pago automático.");
	}
}
