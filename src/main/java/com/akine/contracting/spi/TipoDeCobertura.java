package com.akine.contracting.spi;

/** Como paga la obra social en una regla de cobertura (V65). */
public enum TipoDeCobertura {

	/** Paga el arancel completo: coseguro cero. No lleva valor. */
	TOTAL,

	/** Paga un porcentaje del arancel. Valor de 0 a 100. */
	PORCENTAJE,

	/** Paga un monto fijo, con tope en el arancel. Valor mayor o igual a cero. */
	MONTO,

	/** No cubre: el paciente paga el arancel completo. Gana sobre cualquier otra regla. No lleva valor. */
	NO_CUBRE;

	public boolean llevaValor() {
		return this == PORCENTAJE || this == MONTO;
	}
}
