package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Correccion de nombre y zona horaria de una sede desde la consola de plataforma (06/12/2026). */
@Schema(description = "Nombre y zona horaria de una sede, con la version para bloqueo optimista")
public record EdicionDeSedeDesdePlataformaRequest(

		@Schema(description = "Nuevo nombre. Omitirlo o enviarlo vacio lo deja como esta",
				example = "Sede Centro", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Size(max = 160, message = "El nombre no puede superar los 160 caracteres")
		String name,

		@Schema(description = "Nueva zona horaria IANA. Omitirla o enviarla vacia la deja como esta",
				example = "America/Argentina/Cordoba", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Size(max = 64, message = "La zona horaria no puede superar los 64 caracteres")
		String timezone,

		@Schema(description = "Version leida de la sede", example = "3")
		@NotNull(message = "Falta la version de la sede")
		Long version) {
}
