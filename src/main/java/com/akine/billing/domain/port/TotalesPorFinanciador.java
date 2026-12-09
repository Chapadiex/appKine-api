package com.akine.billing.domain.port;

import java.math.BigDecimal;

/**
 * La cuenta corriente de un financiador, una fila por obra social: lo mismo que
 * {@link TotalesDeCuentaCorriente} mas lo retenido, agrupado en una sola consulta para el resumen
 * de todas las obras sociales.
 */
public record TotalesPorFinanciador(
		long financiadorId,
		BigDecimal presentado,
		BigDecimal debitado,
		BigDecimal retenido,
		BigDecimal cobrado,
		BigDecimal saldo) {

	private static final BigDecimal CERO = BigDecimal.ZERO.setScale(2);

	public TotalesPorFinanciador {
		presentado = presentado == null ? CERO : presentado;
		debitado = debitado == null ? CERO : debitado;
		retenido = retenido == null ? CERO : retenido;
		cobrado = cobrado == null ? CERO : cobrado;
		saldo = saldo == null ? CERO : saldo;
	}
}
