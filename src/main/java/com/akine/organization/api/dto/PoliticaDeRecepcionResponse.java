package com.akine.organization.api.dto;

import com.akine.organization.application.PoliticaDeRecepcionView;
import com.akine.organization.spi.ModoCobroPrevio;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PoliticaDeRecepcion", description = "Como recibe el centro a sus pacientes")
public record PoliticaDeRecepcionResponse(

		@Schema(description = "Identificador de la organizacion", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
		long organizationId,

		@Schema(description = "Version para el bloqueo optimista; 0 si el centro nunca la edito", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
		long version,

		@Schema(description = "`APAGADO`: no se pide cobrar antes de atender. `AVISO`: la recepcion muestra "
				+ "el cobro pendiente y deja seguir. `OBLIGATORIO`: sin el cobro no se pasa a la sala de "
				+ "espera, salvo excepcion con motivo.", example = "AVISO", requiredMode = Schema.RequiredMode.REQUIRED)
		ModoCobroPrevio cobroPrevio) {

	public static PoliticaDeRecepcionResponse from(PoliticaDeRecepcionView vista) {
		return new PoliticaDeRecepcionResponse(vista.organizationId(), vista.version(), vista.cobroPrevio());
	}
}
