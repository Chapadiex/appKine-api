package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Un tipo de cambio nuevo: pesos por dolar con que se cobran los precios desde vigenteDesde")
public record CargarTipoDeCambioRequest(
		@Schema(description = "Pesos argentinos por dolar, mayor a cero y hasta 100000, con hasta dos decimales",
				example = "1200.00")
		@NotNull(message = "Indicá cuántos pesos por dólar es el tipo de cambio") BigDecimal arsPorUsd,
		@Schema(description = "Desde cuando rige; sin dato, desde ahora. No puede ser anterior a ahora",
				example = "2026-11-28T12:00:00Z")
		Instant vigenteDesde) {
}
