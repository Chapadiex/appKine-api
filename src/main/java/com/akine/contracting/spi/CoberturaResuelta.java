package com.akine.contracting.spi;

import java.math.BigDecimal;

/**
 * El resultado de aplicar las reglas a una practica: coseguro = arancel − lo que paga la obra social.
 *
 * <p>Es una lectura VIVA, para decidir y mostrar. Quien registra una prestacion copia los tres
 * importes y el id de la regla a sus propias columnas: lo ya atendido no cambia cuando cambian el
 * arancel o la regla.
 *
 * @param porcentajeFinanciador lo que paga la obra social sobre el arancel, de 0 a 100 con dos
 *                              decimales, aunque la regla sea de monto fijo. Cero si el arancel es cero
 * @param regla                 la regla que se aplico; {@code null} en PARTICULAR y SIN_REGLA
 */
public record CoberturaResuelta(
		BigDecimal arancel,
		BigDecimal pagaFinanciador,
		BigDecimal coseguro,
		BigDecimal porcentajeFinanciador,
		Origen origen,
		ReglaDeCobertura regla) {

	/** De donde salio el resultado. */
	public enum Origen {

		/** Atencion sin obra social: el paciente paga el arancel. */
		PARTICULAR,

		/** La obra social no tiene una regla vigente que coincida: se cobra como particular. */
		SIN_REGLA,

		/** Se aplico la regla base (sin plan, practica ni sede puntual). */
		REGLA_GENERAL,

		/** Se aplico una regla de un plan, una practica o una sede puntual. */
		EXCEPCION,

		/** Una regla NO_CUBRE coincide: no hay cobertura, aunque exista otra mas especifica. */
		EXCLUSION
	}

	public boolean conCobertura() {
		return origen == Origen.REGLA_GENERAL || origen == Origen.EXCEPCION;
	}
}
