package com.akine.organization.api.dto;

import com.akine.organization.application.ServicioDeIaService.Estado;
import com.akine.organization.spi.NivelIa;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * Como tiene IA el centro. Con IA integrada o sin IA no trae nada de ninguna clave: la credencial de plataforma
 * no la ve el centro. Nunca trae una clave, solo sus ultimos cuatro caracteres.
 */
@Schema(name = "ServicioDeIa")
public record ServicioDeIaResponse(
		@Schema(description = "INTEGRADA: la plataforma presta la IA con su propia clave. PROPIA: el centro carga "
				+ "su clave de Anthropic. NINGUNA: no contrato IA. La define el plan",
				requiredMode = Schema.RequiredMode.REQUIRED)
		NivelIa nivelIa,
		@Schema(description = "El modelo de Claude con el que se atiende. Solo con PROPIA y solo para el "
				+ "ORG_ADMIN", example = "claude-sonnet-5-5")
		String modelo,
		@Schema(description = "La clave de Anthropic del centro. Solo con PROPIA, solo para el ORG_ADMIN y "
				+ "solo si cargo una")
		ClaveDeAnthropicDelCentro clave,
		@Schema(description = "Consumo del mes. Con INTEGRADA: USD, cupo, porcentaje, consultas restantes y fecha estimada "
				+ "de agotamiento, para cualquier miembro. Con PROPIA: solo el estimado del mes, solo para el "
				+ "ORG_ADMIN (la plataforma no lo ve)")
		ConsumoDeIaResponse consumo) {

	/** Lo que se puede mostrar de la clave. */
	@Schema(name = "ClaveDeAnthropicDelCentro")
	public record ClaveDeAnthropicDelCentro(
			@Schema(description = "Los ultimos cuatro caracteres, para reconocerla en Claude Console",
					requiredMode = Schema.RequiredMode.REQUIRED, example = "x7Qa")
			String ultimos4,
			@Schema(description = "false si no se puede descifrar (cambio la clave del despliegue): hay que volver a "
					+ "cargarla", requiredMode = Schema.RequiredMode.REQUIRED)
			boolean utilizable,
			@Schema(description = "Quien la cargo")
			String cargadaPor,
			@Schema(description = "Cuando se cargo")
			Instant cargadaEn) {
	}

	public static ServicioDeIaResponse de(Estado e) {
		return new ServicioDeIaResponse(e.nivelIa(), e.modelo(), e.clave() == null ? null
				: new ClaveDeAnthropicDelCentro(e.clave().ultimos4(), e.clave().utilizable(), e.clave().cargadaPor(),
						e.clave().cargadaEn()),
				ConsumoDeIaResponse.delCentro(e.consumo()));
	}
}
