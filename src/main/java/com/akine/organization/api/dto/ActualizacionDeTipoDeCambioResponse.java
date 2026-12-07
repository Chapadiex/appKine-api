package com.akine.organization.api.dto;

import com.akine.organization.application.TipoDeCambioService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Resultado de traer el tipo de cambio de internet")
public record ActualizacionDeTipoDeCambioResponse(
		@Schema(description = "El tipo de cambio que rige despues de la consulta") TipoDeCambioResponse vigente,
		@Schema(description = "Si se cargo uno nuevo; falso si la cotizacion era igual a la vigente")
		boolean actualizado,
		@Schema(description = "Pesos por dolar que publico la fuente", example = "1645.00") BigDecimal publicado,
		@Schema(description = "Cuando la actualizo la fuente; nulo si no lo dice", nullable = true)
		Instant publicadoEn,
		@Schema(description = "De donde salio", example = "Banco Nación, dólar oficial (venta), vía dolarapi.com")
		String fuente) {

	public static ActualizacionDeTipoDeCambioResponse from(TipoDeCambioService.ActualizacionDeTipoDeCambio a) {
		return new ActualizacionDeTipoDeCambioResponse(TipoDeCambioResponse.from(a.vigente()), a.actualizado(),
				a.cotizacion().arsPorUsd(), a.cotizacion().publicadaEn(), a.cotizacion().fuente());
	}
}
