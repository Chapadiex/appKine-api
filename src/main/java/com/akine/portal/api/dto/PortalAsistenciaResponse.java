package com.akine.portal.api.dto;

import com.akine.activity.spi.ActividadDePersona.AsistenciaDePersona;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Una asistencia registrada a una clase")
public record PortalAsistenciaResponse(long claseId, String titulo, Instant inicio,
		@Schema(description = "PRESENTE, PRESENTE_TARDE o AUSENTE") String resultado) {

	public static PortalAsistenciaResponse de(AsistenciaDePersona a) {
		return new PortalAsistenciaResponse(a.claseId(), a.titulo(), a.inicio(), a.resultado());
	}
}
