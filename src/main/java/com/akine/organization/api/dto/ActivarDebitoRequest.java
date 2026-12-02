package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Activar el debito automatico de la suscripcion con Mercado Pago")
public record ActivarDebitoRequest(
		@Schema(description = "Correo de la cuenta de Mercado Pago que paga; tiene que coincidir con el de esa cuenta",
				example = "admin@centro.test")
		@NotBlank @Email @Size(max = 254)
		String emailPagador) {
}
