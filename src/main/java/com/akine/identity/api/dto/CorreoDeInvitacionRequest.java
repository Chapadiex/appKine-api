package com.akine.identity.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Correo de un administrador invitado desde la consola de plataforma (06/12/2026). */
@Schema(description = "Correo al que se invita a administrar el centro")
public record CorreoDeInvitacionRequest(
		@Schema(description = "Correo del administrador", example = "ana@centro.com",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "Indica el correo del administrador")
		@Email(message = "El correo no tiene un formato valido")
		@Size(max = 254, message = "El correo no puede superar los 254 caracteres")
		String email) {
}
