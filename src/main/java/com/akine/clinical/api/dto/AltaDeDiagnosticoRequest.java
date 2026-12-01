package com.akine.clinical.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Alta de un diagnostico propio del centro")
public record AltaDeDiagnosticoRequest(

		@Schema(description = "Nombre. Si ya existe (sin importar mayusculas ni tildes) se devuelve ese",
				example = "Tendinopatia rotuliana", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "El diagnostico necesita un nombre")
		@Size(max = 200, message = "El nombre del diagnostico no puede superar los 200 caracteres")
		String nombre) {
}
