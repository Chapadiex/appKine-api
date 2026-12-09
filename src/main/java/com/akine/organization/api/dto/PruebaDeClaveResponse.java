package com.akine.organization.api.dto;

import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import io.swagger.v3.oas.annotations.media.Schema;

/** Lo que respondio Anthropic al verificar la clave guardada. */
@Schema(name = "PruebaDeClave")
public record PruebaDeClaveResponse(
		@Schema(description = "VALIDA, RECHAZADA (no la reconoce o sin permiso), SIN_MODELO (sin acceso al "
				+ "modelo) o SIN_RESPUESTA (no se pudo hablar con Anthropic)",
				requiredMode = Schema.RequiredMode.REQUIRED,
				allowableValues = {"VALIDA", "RECHAZADA", "SIN_MODELO", "SIN_RESPUESTA"})
		String resultado,
		@Schema(description = "El detalle para el administrador", requiredMode = Schema.RequiredMode.REQUIRED)
		String detalle) {

	public static PruebaDeClaveResponse de(VerificacionDeClave v) {
		return new PruebaDeClaveResponse(v.resultado().name(), v.detalle());
	}
}
