package com.akine.assistant.api.dto;

import com.akine.assistant.application.ProveedorDelAsistenteService.EstadoDelProveedor;
import com.akine.assistant.domain.EleccionDeProveedor;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** Con que modelo responde el asistente del centro. Nunca trae la clave: solo sus ultimos cuatro caracteres. */
@Schema(name = "ProveedorDelAsistente")
public record ProveedorDelAsistenteResponse(
		@Schema(description = "El modelo elegido", requiredMode = Schema.RequiredMode.REQUIRED)
		EleccionDeProveedor eleccion,
		@Schema(description = "El proveedor del servidor (claude, compatible o prueba), el que responde con "
				+ "SERVIDOR y si Claude no responde")
		String proveedorDelServidor,
		@Schema(description = "El modelo del servidor, si se conoce", example = "qwen3.6:35b-a3b")
		String modeloDelServidor,
		@Schema(description = "El modelo de Claude que se usa con la clave del centro",
				requiredMode = Schema.RequiredMode.REQUIRED, example = "claude-opus-5-5")
		String modeloClaude,
		@Schema(description = "La clave de Anthropic del centro, o vacio si no cargo ninguna")
		ClaveDeAnthropic clave) {

	/** Lo que se puede mostrar de la clave. */
	@Schema(name = "ClaveDeAnthropicDelCentro")
	public record ClaveDeAnthropic(
			@Schema(description = "Los ultimos cuatro caracteres, para reconocerla en Claude Console",
					requiredMode = Schema.RequiredMode.REQUIRED, example = "x7Qa")
			String ultimos4,
			@Schema(description = "false si no se puede descifrar (cambio la clave del despliegue): hay que "
					+ "volver a cargarla", requiredMode = Schema.RequiredMode.REQUIRED)
			boolean utilizable,
			@Schema(description = "Quien la cargo")
			String cargadaPor,
			@Schema(description = "Cuando se cargo")
			Instant cargadaEn) {
	}

	public static ProveedorDelAsistenteResponse de(EstadoDelProveedor e) {
		return new ProveedorDelAsistenteResponse(e.eleccion(), e.proveedorDelServidor(), e.modeloDelServidor(),
				e.modeloClaude(), e.tieneClave()
						? new ClaveDeAnthropic(e.ultimos4(), e.claveUtilizable(), e.cargadaPor(), e.cargadaEn())
						: null);
	}
}
