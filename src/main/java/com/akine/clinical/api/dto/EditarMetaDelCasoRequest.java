package com.akine.clinical.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Edicion de una meta del caso: valor y fecha objetivo, completos. La medida "
		+ "y el lado no cambian: eso es otra meta (0.239.0)")
public record EditarMetaDelCasoRequest(

		@Schema(description = "Valor buscado, dentro del rango de la medida", example = "120",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "El valor de la meta es obligatorio")
		BigDecimal valor,

		@Schema(description = "Para cuando se busca. Ausente la deja sin fecha",
				example = "2027-01-15")
		LocalDate fechaObjetivo,

		@Schema(description = "Version que se leyo. Si quedo vieja, 409", example = "0",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La version esperada es obligatoria")
		Long expectedVersion) {
}
