package com.akine.organization.api.dto;

import com.akine.organization.spi.ModoCobroPrevio;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Como recibe el centro a sus pacientes. Reemplazo completo, con la version leida")
public record UpdatePoliticaDeRecepcionRequest(

		@Schema(description = "Cobro antes de atender", example = "OBLIGATORIO")
		@NotNull(message = "Indica si el centro cobra antes de atender") ModoCobroPrevio cobroPrevio,

		@Schema(description = "Version leida", example = "0")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
