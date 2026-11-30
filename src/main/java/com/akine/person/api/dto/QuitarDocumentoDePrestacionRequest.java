package com.akine.person.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Quitar el documento de una prestacion (RQ-REC-09). Quita el vinculo, no el adjunto. */
@Schema(description = "Quita el documento de la prestacion. El archivo sigue entre los documentos "
		+ "del paciente")
public record QuitarDocumentoDePrestacionRequest(

		@Schema(
				description = "Motivo declarado. Obligatorio",
				example = "Se adjunto al turno equivocado",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "El motivo es obligatorio")
		@Size(max = 280, message = "El motivo no puede superar los 280 caracteres")
		String motivo,

		@Schema(
				description = "Version que el cliente leyo. Si no coincide, la operacion se "
						+ "rechaza con 409 en vez de pisar el cambio ajeno",
				example = "0",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@PositiveOrZero(message = "La version esperada no puede ser negativa")
		long expectedVersion) {
}
