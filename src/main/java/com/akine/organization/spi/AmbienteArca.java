package com.akine.organization.spi;

/**
 * Contra que ARCA autoriza el centro sus comprobantes. {@code SIMULADO} no sale a la red: AKINE
 * responde como ARCA, con tickets y CAE ficticios. Es el valor por defecto.
 */
public enum AmbienteArca {
	SIMULADO,
	HOMOLOGACION,
	PRODUCCION;

	public boolean real() {
		return this != SIMULADO;
	}
}
