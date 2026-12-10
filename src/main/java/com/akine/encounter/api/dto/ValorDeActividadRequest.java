package com.akine.encounter.api.dto;

import com.akine.encounter.domain.ActividadEnmendada;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "El valor de una actividad del caso en la sesion, de 0 (no puede) a 10 "
		+ "(como antes) (0.239.0)")
public record ValorDeActividadRequest(

		@Schema(description = "Actividad del caso de la sesion", example = "3",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La actividad es obligatoria")
		@Positive(message = "La actividad no es valida")
		Long actividadId,

		@Schema(description = "De 0 a 10", example = "6", minimum = "0", maximum = "10",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "El valor de la actividad es obligatorio")
		@Min(value = 0, message = "El valor de la actividad va de 0 a 10")
		@Max(value = 10, message = "El valor de la actividad va de 0 a 10")
		Integer valor) {

	public ActividadEnmendada aDominio() {
		return new ActividadEnmendada(actividadId, valor);
	}
}
