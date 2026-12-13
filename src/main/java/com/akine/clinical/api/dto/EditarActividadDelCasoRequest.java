package com.akine.clinical.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Cambio de nombre de una actividad del caso (0.239.0)")
public record EditarActividadDelCasoRequest(

		@Schema(description = "Nuevo nombre", example = "Subir escaleras sin baranda",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "El nombre de la actividad es obligatorio")
		@Size(max = 80, message = "El nombre de la actividad no puede superar los 80 caracteres")
		String nombre,

		@Schema(description = "Version que se leyo. Si quedo vieja, 409", example = "0",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La version esperada es obligatoria")
		Long expectedVersion) {
}
