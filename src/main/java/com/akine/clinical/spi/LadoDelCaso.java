package com.akine.clinical.spi;

/**
 * Lado del cuerpo del caso (V93). Los mismos cuatro valores que {@code sesion.dolor_lateralidad},
 * para que el caso y sus sesiones hablen igual.
 */
public enum LadoDelCaso {
	IZQUIERDA,
	DERECHA,
	BILATERAL,
	NO_APLICA
}
