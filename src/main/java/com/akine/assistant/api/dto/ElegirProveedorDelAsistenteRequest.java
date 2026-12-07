package com.akine.assistant.api.dto;

import com.akine.assistant.domain.EleccionDeProveedor;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Con que modelo responde el asistente del centro. */
@Schema(name = "ElegirProveedorDelAsistente")
public record ElegirProveedorDelAsistenteRequest(
		@Schema(description = "SERVIDOR: el modelo del servidor. CLAUDE: Claude con la clave del centro (exige "
				+ "haberla cargado)", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La elección de modelo es obligatoria")
		EleccionDeProveedor eleccion) {
}
