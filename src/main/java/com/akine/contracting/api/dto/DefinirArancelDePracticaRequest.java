package com.akine.contracting.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

@Schema(description = "Arancel de una practica para la organizacion")
public record DefinirArancelDePracticaRequest(

		@Schema(description = "Lo que vale la practica", example = "22000.00",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "El arancel es obligatorio")
		@DecimalMin(value = "0.00", message = "El arancel no puede ser negativo")
		@Digits(integer = 10, fraction = 2, message = "El arancel admite 2 decimales")
		BigDecimal arancel,

		@Schema(description = "Servicio al que pertenece la practica. Obligatorio la primera vez; "
				+ "omitido despues, no cambia", example = "7",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El identificador del servicio tiene que ser positivo")
		Long servicioId,

		@Schema(description = "Version leida del arancel. Se omite solo si la practica todavia no "
				+ "tenia arancel", example = "0", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@PositiveOrZero(message = "La version no puede ser negativa")
		Long expectedVersion) {
}
