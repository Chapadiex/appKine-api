package com.akine.billing.application;

/**
 * De quien vino o a quien fue la plata de un movimiento.
 *
 * @param tipo   {@code PACIENTE}, {@code FINANCIADOR} o {@code EGRESO}
 * @param id     el id que la pantalla usa para enlazar: la persona, el financiador o el egreso
 * @param nombre lo que se muestra; {@code null} si el origen ya no lo puede decir
 */
public record ContraparteDeMovimiento(String tipo, long id, String nombre) {

	public static final String PACIENTE = "PACIENTE";
	public static final String FINANCIADOR = "FINANCIADOR";
	public static final String EGRESO = "EGRESO";
}
