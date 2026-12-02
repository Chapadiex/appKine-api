package com.akine.organization.api.dto;

import com.akine.organization.application.DebitoAutomaticoService.DebitoIniciado;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Debito creado: el frontend redirige a initPoint para autorizarlo en Mercado Pago")
public record DebitoIniciadoResponse(
		@Schema(description = "Identificador publico del debito", example = "3f6c2a9e-8b1d-4c7a-9e2f-1a2b3c4d5e6f")
		UUID referencia,
		@Schema(description = "URL de Mercado Pago donde el centro autoriza el debito")
		String initPoint) {

	public static DebitoIniciadoResponse from(DebitoIniciado debito) {
		return new DebitoIniciadoResponse(debito.referencia(), debito.initPoint());
	}
}
