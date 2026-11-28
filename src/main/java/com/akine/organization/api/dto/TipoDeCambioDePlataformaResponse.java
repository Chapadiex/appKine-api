package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "El tipo de cambio vigente para la plataforma")
public record TipoDeCambioDePlataformaResponse(
		@Schema(description = "El vigente; nulo si todavia no se cargo ninguno (sin el no se cotiza en pesos)",
				nullable = true)
		TipoDeCambioResponse vigente) {
}
