package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

@Schema(name = "FijarCupoDeIa")
public record FijarCupoDeIaRequest(
		@Schema(description = "Cupo mensual en dolares; rige desde ahora y la historia anterior se conserva",
				requiredMode = Schema.RequiredMode.REQUIRED, example = "30.00")
		@NotNull(message = "El cupo es obligatorio")
		@DecimalMin(value = "0.01", message = "El cupo tiene que ser mayor a cero")
		@DecimalMax(value = "100000", message = "El cupo admite hasta 100000 dolares")
		BigDecimal cupoUsd) {
}
