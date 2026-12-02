package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Pago o anulacion de un cargo de ajuste pendiente")
public record ResolverCargoRequest(
		@Schema(description = "true: se registra pagado; false: se anula", example = "true")
		boolean pagado,
		@Schema(description = "Medio de pago, comprobante o motivo de la anulacion", example = "Transferencia")
		@Size(max = 200, message = "La nota tiene hasta 200 caracteres")
		String nota) {
}
