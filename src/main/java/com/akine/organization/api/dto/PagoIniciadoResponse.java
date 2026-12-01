package com.akine.organization.api.dto;

import com.akine.organization.application.PagoService.PagoIniciado;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Pago creado: el frontend redirige a initPoint (Checkout Pro de Mercado Pago)")
public record PagoIniciadoResponse(
		@Schema(description = "Identificador publico del intento de pago",
				example = "3f6c2a9e-8b1d-4c7a-9e2f-1a2b3c4d5e6f")
		UUID intentoId,
		@Schema(description = "URL de Checkout Pro a la que se redirige para pagar")
		String initPoint) {

	public static PagoIniciadoResponse from(PagoIniciado pago) {
		return new PagoIniciadoResponse(pago.intentoId(), pago.initPoint());
	}
}
