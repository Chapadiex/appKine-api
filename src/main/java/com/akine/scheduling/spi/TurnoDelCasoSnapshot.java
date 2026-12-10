package com.akine.scheduling.spi;

import java.time.Instant;

/**
 * Un turno de un Caso Clinico, con lo que hace falta para medir adherencia (M31).
 *
 * <p>Es un hecho <b>administrativo</b>: que un turno este {@code AUSENTE} o {@code CANCELADO} no
 * prueba nada clinico (DP-05). Quien lo consume lo cuenta aparte de las sesiones.
 *
 * @param estado            {@code RESERVADO}, {@code CONFIRMADO}, {@code CANCELADO} o {@code AUSENTE}
 * @param origenCancelacion {@code PACIENTE}, {@code PROFESIONAL} o {@code INSTITUCION}; {@code null}
 *                          si el turno no se cancelo
 * @param practicaId        la practica de la sede del turno (AKINE-turno-por-practica); {@code null}
 *                          en un turno de clase grupal
 * @param profesionalMembershipId quien atiende el turno; {@code null} si no tiene profesional
 */
public record TurnoDelCasoSnapshot(
		long turnoId,
		Instant inicio,
		String estado,
		String origenCancelacion,
		Long practicaId,
		Long profesionalMembershipId) {
}
