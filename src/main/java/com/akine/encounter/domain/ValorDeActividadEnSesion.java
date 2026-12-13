package com.akine.encounter.domain;

import java.time.Instant;

/**
 * Un punto de la serie de una actividad del caso: su valor en una sesion cerrada (V96). Es lo que
 * lee el calculo de la evolucion.
 *
 * @param numeroEnCaso numero de la sesion dentro del caso, o {@code null} si no se asigno
 */
public record ValorDeActividadEnSesion(
		Long actividadId,
		Long sesionId,
		Integer numeroEnCaso,
		Instant iniciadaEn,
		int valor) {
}
