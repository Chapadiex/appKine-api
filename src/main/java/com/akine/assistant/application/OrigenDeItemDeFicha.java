package com.akine.assistant.application;

/**
 * De donde sale un item de la propuesta de ficha: {@code MODELO} lo propuso el modelo y paso el
 * control; {@code SIN_UBICAR} es una frase dictada que ninguna cita cubrio; {@code NEGADO} es un dato
 * que el paciente nego: una observacion ("sin alergias conocidas") que no se carga como dato, o una
 * {@code CONDICION} de la lista ("no es hipertenso") que la pantalla saca de la ficha.
 */
public enum OrigenDeItemDeFicha {
	MODELO,
	SIN_UBICAR,
	NEGADO
}
