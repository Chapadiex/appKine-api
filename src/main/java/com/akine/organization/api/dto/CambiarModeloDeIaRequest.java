package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "CambiarModeloDeIa")
public record CambiarModeloDeIaRequest(
		@Schema(description = "Uno de los modelos permitidos (lista cerrada en configuracion, ver modelosPermitidos)",
				requiredMode = Schema.RequiredMode.REQUIRED, example = "claude-haiku-5-5")
		@NotBlank(message = "El modelo es obligatorio")
		@Size(max = 80, message = "El modelo admite hasta 80 caracteres")
		String modelo) {
}
