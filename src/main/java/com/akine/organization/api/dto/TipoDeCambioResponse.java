package com.akine.organization.api.dto;

import com.akine.organization.domain.TipoDeCambio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Un tipo de cambio de la plataforma: pesos por dolar con que se cobran los precios")
public record TipoDeCambioResponse(
		@Schema(description = "Pesos argentinos por dolar", example = "1200.00") BigDecimal arsPorUsd,
		@Schema(description = "Desde cuando rige", example = "2026-11-28T12:00:00Z") Instant vigenteDesde,
		@Schema(description = "Cuenta de plataforma que lo cargo o lo pidio; nulo si lo trajo el job",
				example = "1", nullable = true)
		Long cargadoPor,
		@Schema(description = "MANUAL si lo cargo la plataforma; AUTOMATICO si se trajo de internet (dolar "
				+ "oficial del Banco Nacion, venta)", example = "MANUAL")
		TipoDeCambio.Origen origen) {

	public static TipoDeCambioResponse from(TipoDeCambio tipoDeCambio) {
		return new TipoDeCambioResponse(tipoDeCambio.arsPorUsd(), tipoDeCambio.vigenteDesde(),
				tipoDeCambio.cargadoPor(), tipoDeCambio.origen());
	}
}
