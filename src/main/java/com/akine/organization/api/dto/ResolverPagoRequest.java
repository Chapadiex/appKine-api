package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Resolucion de un pago a revisar sin registrar cobro")
public record ResolverPagoRequest(
		@Schema(description = "Que se hizo con el pago (por ejemplo, devuelto por fuera); queda en el intento",
				example = "Se devolvio el importe por transferencia")
		@NotBlank(message = "Indicá la nota de resolución")
		@Size(max = 200, message = "La nota admite hasta 200 caracteres") String nota) {
}
