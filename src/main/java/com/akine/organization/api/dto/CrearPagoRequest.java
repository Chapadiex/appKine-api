package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Pago de la suscripcion con Mercado Pago. El monto lo calcula el servidor")
public record CrearPagoRequest(
		@Schema(description = "Meses que se pagan, de 1 a 12", example = "6")
		@NotNull(message = "Los meses son obligatorios")
		@Min(value = 1, message = "Los meses van de 1 a 12")
		@Max(value = 12, message = "Los meses van de 1 a 12")
		Integer meses) {
}
