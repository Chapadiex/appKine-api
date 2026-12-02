package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Activar el debito automatico de la suscripcion con Mercado Pago")
public record ActivarDebitoRequest(
		@Schema(description = "Correo de la cuenta de Mercado Pago que paga; tiene que coincidir con el de esa cuenta",
				example = "admin@centro.test")
		@NotBlank(message = "El correo de la cuenta de Mercado Pago es obligatorio")
		@Email(message = "El correo de la cuenta de Mercado Pago no tiene un formato válido")
		@Size(max = 254, message = "El correo no puede superar los 254 caracteres")
		String emailPagador) {
}
