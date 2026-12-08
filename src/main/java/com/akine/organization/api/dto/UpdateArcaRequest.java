package com.akine.organization.api.dto;

import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos del centro para ARCA. Reemplazo completo, con la version leida")
public record UpdateArcaRequest(

		@Schema(description = "CUIT emisor, con o sin guiones", example = "20-12345678-6")
		@NotBlank(message = "El CUIT es obligatorio")
		@Size(max = 13, message = "El CUIT tiene 11 digitos") String cuit,

		@Schema(description = "Condicion frente al IVA", example = "MONOTRIBUTO")
		@NotNull(message = "Indica la condicion frente al IVA") CondicionIva condicionIva,

		@Schema(description = "Punto de venta de tipo web services", example = "1")
		@NotNull(message = "El punto de venta es obligatorio")
		@Min(value = 1, message = "El punto de venta va de 1 a 99998")
		@Max(value = 99998, message = "El punto de venta va de 1 a 99998") Integer puntoVenta,

		@Schema(description = "Ambiente", example = "SIMULADO")
		@NotNull(message = "Indica el ambiente") AmbienteArca ambiente,

		@Schema(description = "true: cada cobro nuevo se factura apenas se registra; false: con el boton Facturar. "
				+ "Sin el campo no cambia", example = "false", nullable = true)
		Boolean facturarCobrosAutomaticamente,

		@Schema(description = "Version leida", example = "0")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
