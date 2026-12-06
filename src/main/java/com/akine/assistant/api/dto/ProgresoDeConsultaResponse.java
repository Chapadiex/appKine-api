package com.akine.assistant.api.dto;

import com.akine.assistant.application.ProgresoDeConsultas;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Lo que el asistente hizo hasta ahora en una consulta en curso. */
@Schema(description = "Los pasos que el asistente fue haciendo en una consulta en curso, en orden. El ultimo es el "
		+ "que esta haciendo, salvo que `terminada` sea true.")
public record ProgresoDeConsultaResponse(
		@ArraySchema(schema = @Schema(example = "Revisando la agenda"),
				arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
						description = "Textos para mostrar a quien espera, del primero al ultimo"))
		List<String> pasos,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "La respuesta ya salio")
		boolean terminada) {

	public static ProgresoDeConsultaResponse de(ProgresoDeConsultas.Progreso progreso) {
		return new ProgresoDeConsultaResponse(progreso.pasos(), progreso.terminada());
	}
}
