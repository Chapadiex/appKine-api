package com.akine.clinical.application;

import com.akine.clinical.domain.ActividadDelCaso;

import java.time.Instant;

/** Una actividad viva del caso (V96). */
public record ActividadDelCasoView(
		long id,
		long casoId,
		String nombre,
		int orden,
		long creadaPor,
		Instant creadaEn,
		long version) {

	static ActividadDelCasoView de(ActividadDelCaso actividad) {
		return new ActividadDelCasoView(
				actividad.getId(),
				actividad.getCasoId(),
				actividad.getNombre(),
				actividad.getOrden(),
				actividad.getCreadaPor(),
				actividad.getCreatedAt(),
				actividad.getVersion());
	}
}
