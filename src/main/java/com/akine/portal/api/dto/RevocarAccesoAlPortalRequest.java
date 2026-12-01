package com.akine.portal.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevocarAccesoAlPortalRequest(
		@NotBlank(message = "El motivo es obligatorio")
		@Size(max = 280, message = "El motivo no puede superar los 280 caracteres") String motivo) {
}
