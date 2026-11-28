package com.akine.billing.domain.exception;

/**
 * La deuda no admite la baja de su saldo (409): no es de un financiador, o no esta cobrada en parte.
 *
 * <p>Una deuda sin ningun cobro se anula; una saldada no tiene nada que dar de baja.
 */
public class SaldoNoSeDaDeBajaException extends RuntimeException {

	private final String estado;

	public SaldoNoSeDaDeBajaException(Long obligacionId, String estado, String porque) {
		super("La deuda " + obligacionId + " no admite la baja de su saldo: " + porque);
		this.estado = estado;
	}

	public String getEstado() {
		return estado;
	}
}
