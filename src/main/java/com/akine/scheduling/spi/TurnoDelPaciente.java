package com.akine.scheduling.spi;

import java.time.Instant;

/** Un turno visto por el propio paciente: sin nada de la operacion interna de la agenda. */
public record TurnoDelPaciente(
		long id,
		long consultorioId,
		String consultorioNombre,
		String direccion,
		String timezone,
		long ofertaId,
		String ofertaNombre,
		String profesionalNombre,
		Instant inicio,
		Instant fin,
		String estado,
		String origen,
		Long casoId,
		boolean vivo,
		Long practicaId) {
}
