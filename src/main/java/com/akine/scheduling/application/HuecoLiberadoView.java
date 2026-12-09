package com.akine.scheduling.application;

import java.time.Instant;

/**
 * Un horario que se libero por una cancelacion, sigue libre y le sirve a alguien de la lista de espera.
 *
 * @param turnoId           el turno cancelado: con el se piden las coincidencias y se asigna
 * @param origenCancelacion quien cancelo (PACIENTE, PROFESIONAL, INSTITUCION), o null si no se declaro
 * @param enEspera          cuantas entradas activas lo aceptan
 */
public record HuecoLiberadoView(
		long turnoId,
		long ofertaId,
		String ofertaNombre,
		Long profesionalId,
		String profesionalNombre,
		Instant inicio,
		Instant fin,
		String origenCancelacion,
		Instant canceladoEn,
		int enEspera) {
}
