package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** La clave de API de Anthropic del centro, creada en Claude Console. */
@Schema(name = "CargarClaveDeAnthropic")
public record CargarClaveDeAnthropicRequest(
		@Schema(description = "La clave de API, tal como la muestra Claude Console al crearla. Se verifica con "
				+ "Anthropic, se guarda cifrada y no se vuelve a mostrar",
				requiredMode = Schema.RequiredMode.REQUIRED, example = "sk-ant-api03-...", format = "password",
				accessMode = Schema.AccessMode.WRITE_ONLY)
		@NotBlank(message = "La clave es obligatoria")
		@Size(max = 300, message = "La clave admite hasta 300 caracteres")
		String clave) {

	/** Sin la clave: el request puede terminar en un log. */
	@Override
	public String toString() {
		return "CargarClaveDeAnthropicRequest[clave=***]";
	}
}
