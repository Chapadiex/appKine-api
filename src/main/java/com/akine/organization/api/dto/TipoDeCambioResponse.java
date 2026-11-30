package com.akine.organization.api.dto;

import com.akine.organization.domain.TipoDeCambio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Un tipo de cambio cargado por la plataforma: pesos por dolar con que se cobran los precios")
public record TipoDeCambioResponse(
		@Schema(description = "Pesos argentinos por dolar", example = "1200.00") BigDecimal arsPorUsd,
		@Schema(description = "Desde cuando rige", example = "2026-11-28T12:00:00Z") Instant vigenteDesde,
		@Schema(description = "Cuenta de plataforma que lo cargo", example = "1") Long cargadoPor) {

	public static TipoDeCambioResponse from(TipoDeCambio tipoDeCambio) {
		return new TipoDeCambioResponse(tipoDeCambio.arsPorUsd(), tipoDeCambio.vigenteDesde(),
				tipoDeCambio.cargadoPor());
	}
}
