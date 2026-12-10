package com.akine.clinical.api.dto;

import com.akine.clinical.spi.LadoDeLaMedida;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Alta de una meta del caso: el valor al que se quiere llevar una medida del "
		+ "catalogo, de un lado (0.239.0)")
public record RegistrarMetaDelCasoRequest(

		@Schema(description = "Medida del catalogo de mediciones. Tiene que estar vigente y ser "
				+ "NUMERICO o ESCALA", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La definicion de medida de la meta es obligatoria")
		Long definicionId,

		@Schema(description = "Lado. Si se omite, NO_APLICA", example = "DERECHA")
		LadoDeLaMedida lateralidad,

		@Schema(description = "Valor buscado, en la unidad de la medida y dentro de su rango",
				example = "120", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "El valor de la meta es obligatorio")
		BigDecimal valor,

		@Schema(description = "Para cuando se busca. Opcional", example = "2027-01-15")
		LocalDate fechaObjetivo) {
}
