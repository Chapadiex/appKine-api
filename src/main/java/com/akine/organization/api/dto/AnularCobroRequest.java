package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Anulacion del ultimo cobro cargado a mano")
public record AnularCobroRequest(
		@Schema(description = "Por que se anula", example = "Cargado por error")
		@NotBlank(message = "Escribí el motivo de la anulación")
		@Size(max = 200, message = "El motivo tiene hasta 200 caracteres")
		String motivo) {
}
