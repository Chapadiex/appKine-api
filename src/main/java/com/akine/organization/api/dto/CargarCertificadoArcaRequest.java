package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(description = "Certificado que emitio ARCA y, si no se genero el pedido en AKINE, su clave privada")
public record CargarCertificadoArcaRequest(

		@Schema(description = "Certificado en PEM (BEGIN CERTIFICATE)")
		@NotBlank(message = "Pega o sube el certificado")
		@Size(max = 20000, message = "El certificado es demasiado largo") String certificadoPem,

		@Schema(description = "Clave privada en PEM sin contraseña. Vacia, se usa la generada en AKINE", nullable = true)
		@Size(max = 20000, message = "La clave es demasiado larga") String clavePrivadaPem,

		@Schema(description = "Version leida", example = "2")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
