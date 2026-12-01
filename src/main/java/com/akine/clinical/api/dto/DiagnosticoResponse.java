package com.akine.clinical.api.dto;

import com.akine.clinical.application.DiagnosticoService.DiagnosticoView;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Diagnostico del catalogo para abrir casos clinicos")
public record DiagnosticoResponse(

		@Schema(description = "Identificador", example = "17", requiredMode = Schema.RequiredMode.REQUIRED)
		long id,

		@Schema(description = "Nombre", example = "Lumbalgia mecanica", requiredMode = Schema.RequiredMode.REQUIRED)
		String nombre,

		@Schema(description = "true si lo agrego este centro; false si es del producto",
				requiredMode = Schema.RequiredMode.REQUIRED)
		boolean propia) {

	public static DiagnosticoResponse from(DiagnosticoView diagnostico) {
		return new DiagnosticoResponse(diagnostico.id(), diagnostico.nombre(), diagnostico.propia());
	}
}
