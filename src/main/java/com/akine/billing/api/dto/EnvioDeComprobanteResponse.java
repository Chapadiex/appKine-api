package com.akine.billing.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * El reenvio del comprobante quedo encolado.
 *
 * @param destinatario correo del paciente al que sale
 */
@Schema(name = "EnvioDeComprobante", description = "El correo con el comprobante quedo en cola para salir")
public record EnvioDeComprobanteResponse(
		@Schema(description = "Correo del paciente al que sale el comprobante", requiredMode = Schema.RequiredMode.REQUIRED)
		String destinatario) {
}
