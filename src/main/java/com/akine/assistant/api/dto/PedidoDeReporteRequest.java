package com.akine.assistant.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El pedido de un reporte, escrito con palabras. */
@Schema(description = "El pedido de un reporte, escrito con palabras")
public record PedidoDeReporteRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 300,
				example = "Turnos de los últimos 5 días")
		@NotBlank(message = "El pedido es obligatorio")
		@Size(max = 300, message = "El pedido admite hasta 300 caracteres") String texto) {
}
