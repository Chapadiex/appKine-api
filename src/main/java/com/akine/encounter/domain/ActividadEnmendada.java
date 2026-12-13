package com.akine.encounter.domain;

/** El valor de una actividad como tiene que quedar en una enmienda de la sesion (V96). */
public record ActividadEnmendada(long actividadId, int valor) {

	public ActividadEnmendada {
		SesionActividad.exigirEnRango(valor);
	}
}
