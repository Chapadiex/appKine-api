package com.akine.assistant.application;

/**
 * Campo de la ficha de ingreso al que el modelo propone cargar un dato dictado. Lo fija el esquema
 * JSON de la salida: el modelo no puede devolver un campo fuera de esta lista.
 */
public enum CampoDeFicha {
	OCUPACION,
	PESO,
	ALTURA,
	ACTIVIDAD,
	DETALLE_ACTIVIDAD,
	CONDICION,
	OTRA_CONDICION,
	ANTECEDENTE,
	OBSERVACION
}
