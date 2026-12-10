package com.akine.clinical.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Alta de una actividad que el paciente quiere recuperar. Hasta 3 por caso "
		+ "(0.239.0)")
public record RegistrarActividadDelCasoRequest(

		@Schema(description = "Lo que el paciente quiere poder hacer, en sus palabras. Unico entre "
				+ "las actividades del caso", example = "Subir escaleras",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "El nombre de la actividad es obligatorio")
		@Size(max = 80, message = "El nombre de la actividad no puede superar los 80 caracteres")
		String nombre) {
}
