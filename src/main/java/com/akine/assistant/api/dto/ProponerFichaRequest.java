package com.akine.assistant.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "ProponerFichaDictada")
public record ProponerFichaRequest(
		@Schema(description = "El texto dictado, normalmente el que devolvio la transcripcion",
				requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 4000,
				example = "Pesa setenta y dos kilos, es docente. Tiene diabetes, sedentario. Alérgico a la penicilina.")
		@NotBlank(message = "El texto dictado es obligatorio")
		@Size(max = 4000, message = "El texto dictado admite hasta 4000 caracteres") String texto) {
}
