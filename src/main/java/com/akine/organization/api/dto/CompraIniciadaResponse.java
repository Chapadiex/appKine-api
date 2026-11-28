package com.akine.organization.api.dto;

import com.akine.organization.application.CompraDirectaService.CompraIniciada;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Compra creada: el frontend redirige a initPoint (Checkout Pro de Mercado Pago)")
public record CompraIniciadaResponse(
		@Schema(description = "Referencia publica de la compra; la pagina de resultado la consulta",
				example = "3f6c2a9e-8b1d-4c7a-9e2f-1a2b3c4d5e6f")
		UUID referencia,
		@Schema(description = "URL a la que se redirige para pagar")
		String initPoint) {

	public static CompraIniciadaResponse from(CompraIniciada compra) {
		return new CompraIniciadaResponse(compra.referencia(), compra.initPoint());
	}
}
