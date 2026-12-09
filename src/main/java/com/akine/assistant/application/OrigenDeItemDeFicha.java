package com.akine.assistant.application;

/**
 * De donde sale un item de la propuesta de ficha: {@code MODELO} lo propuso el modelo y paso el
 * control; {@code SIN_UBICAR} es una frase dictada que ninguna cita cubrio; {@code NEGADO} es un dato
 * que el paciente nego ("sin alergias conocidas"), que va a observaciones y no se carga como dato.
 */
public enum OrigenDeItemDeFicha {
	MODELO,
	SIN_UBICAR,
	NEGADO
}
