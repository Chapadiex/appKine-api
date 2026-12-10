package com.akine.clinical.api.dto;

import com.akine.clinical.application.ActividadDelCasoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Una actividad viva del caso (0.239.0)")
public record ActividadDelCasoResponse(

		@Schema(example = "3")
		long id,

		@Schema(example = "17")
		long casoId,

		@Schema(example = "Subir escaleras")
		String nombre,

		@Schema(description = "Orden de presentacion", example = "1")
		int orden,

		@Schema(description = "Cuenta que la registro", example = "11")
		long creadaPor,

		@Schema(description = "Cuando se registro, en UTC")
		Instant creadaEn,

		@Schema(description = "Devolvela al editar", example = "0")
		long version) {

	public static ActividadDelCasoResponse from(ActividadDelCasoView vista) {
		return new ActividadDelCasoResponse(vista.id(), vista.casoId(), vista.nombre(),
				vista.orden(), vista.creadaPor(), vista.creadaEn(), vista.version());
	}
}
