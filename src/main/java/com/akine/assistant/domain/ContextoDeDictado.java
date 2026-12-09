package com.akine.assistant.domain;

/**
 * Para qué se dicta. Cambia solo el vocabulario que se le da a Whisper como contexto; el texto vuelve igual.
 */
public enum ContextoDeDictado {

	/** Lo de siempre: vocabulario de kinesiología. */
	GENERAL,
	/** La ficha de ingreso: suma condiciones, medicamentos y antecedentes. */
	FICHA;

	/** {@code FICHA} (sin distinguir mayúsculas) es la ficha; cualquier otro valor o ausente, el comportamiento de siempre. */
	public static ContextoDeDictado deTexto(String valor) {
		return valor != null && "FICHA".equalsIgnoreCase(valor.strip()) ? FICHA : GENERAL;
	}
}
