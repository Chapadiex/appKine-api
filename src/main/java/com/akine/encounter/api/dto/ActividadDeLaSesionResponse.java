package com.akine.encounter.api.dto;

import com.akine.encounter.application.ActividadDeSesionView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "El valor de una actividad del caso en la sesion (0.239.0)")
public record ActividadDeLaSesionResponse(

		@Schema(example = "3")
		long actividadId,

		@Schema(description = "Nombre actual de la actividad", example = "Subir escaleras")
		String nombre,

		@Schema(description = "Orden de la actividad en el caso", example = "1")
		int orden,

		@Schema(description = "De 0 (no puede) a 10 (como antes)", example = "6")
		int valor,

		@Schema(description = "Ultima escritura, en UTC")
		Instant registradaEn,

		@Schema(description = "Cuenta que lo cargo o corrigio por ultima vez", example = "8")
		long registradaPor) {

	public static ActividadDeLaSesionResponse de(ActividadDeSesionView vista) {
		return new ActividadDeLaSesionResponse(vista.actividadId(), vista.nombre(), vista.orden(),
				vista.valor(), vista.registradaEn(), vista.registradaPor());
	}
}
