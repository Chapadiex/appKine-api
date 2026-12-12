package com.akine.resource.spi;

/**
 * Como se agrupan las medidas en la evolucion del paciente (V99). Las definiciones propias de un
 * centro arrancan en {@link #OTRO} hasta que alguien las clasifique.
 */
public enum GrupoDeMedida {
	FUNCION,
	MOVILIDAD,
	FUERZA,
	EDEMA,
	EQUILIBRIO,
	OTRO
}
