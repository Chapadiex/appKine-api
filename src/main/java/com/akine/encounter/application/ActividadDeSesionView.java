package com.akine.encounter.application;

import java.time.Instant;

/** El valor de una actividad del caso en una sesion (V96). */
public record ActividadDeSesionView(
		long actividadId,
		String nombre,
		int orden,
		int valor,
		Instant registradaEn,
		long registradaPor) {
}
