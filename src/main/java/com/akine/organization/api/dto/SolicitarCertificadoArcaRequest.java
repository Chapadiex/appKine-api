package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Generar la clave y el pedido de certificado, con la version leida")
public record SolicitarCertificadoArcaRequest(

		@Schema(description = "Version leida", example = "1")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
