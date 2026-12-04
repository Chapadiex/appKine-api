package com.akine.contracting.api.dto;

import com.akine.contracting.application.CoberturaViews.ReglaCommand;
import com.akine.contracting.spi.TipoDeCobertura;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Datos de una regla de cobertura. Plan, practica y sede se omiten cuando la "
		+ "regla vale para todos")
public record ReglaCoberturaRequest(

		@Schema(description = "Plan puntual de la obra social. Omitido = todos los planes", example = "88",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El identificador del plan tiene que ser positivo")
		Long planId,

		@Schema(description = "Solo para reglas anteriores a V72: limita la regla a las practicas de ese "
				+ "servicio. Omitido = cualquier practica", example = "7",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El identificador del servicio tiene que ser positivo")
		Long servicioId,

		@Schema(description = "Practica puntual. Omitida = todas", example = "412",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El identificador de la practica tiene que ser positivo")
		Long practicaId,

		@Schema(description = "Sede puntual. Omitida = todas las sedes", example = "20",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El identificador del consultorio tiene que ser positivo")
		Long consultorioId,

		@Schema(description = "Tipo de cobertura", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "El tipo de cobertura es obligatorio")
		TipoDeCobertura tipo,

		@Schema(description = "Porcentaje (0 a 100) para PORCENTAJE o monto fijo para MONTO. No se "
				+ "envia en TOTAL ni en NO_CUBRE", example = "80",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@DecimalMin(value = "0.00", message = "El valor no puede ser negativo")
		@Digits(integer = 10, fraction = 2, message = "El valor admite 2 decimales")
		BigDecimal valor,

		@Schema(description = "Primer dia en que se aplica", example = "2026-01-01",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La fecha de inicio de la vigencia es obligatoria")
		LocalDate vigenciaDesde,

		@Schema(description = "Ultimo dia en que se aplica, INCLUSIVE. Omitido = sin fin",
				example = "2026-12-31", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		LocalDate vigenciaHasta,

		@Schema(description = "Sesiones por mes que cubre a cada paciente con ese plan: si la regla es "
				+ "de una practica cuenta solo esa practica, si no todas. Pasado el tope la sesion se "
				+ "cobra como particular. Omitido = sin tope. No se envia en NO_CUBRE", example = "10",
				requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@Positive(message = "El tope de sesiones por mes tiene que ser mayor que cero")
		Integer limiteSesionesMensual,

		@Schema(description = "Version leida de la regla. Obligatoria al editar; se ignora en el alta "
				+ "y en la simulacion", example = "0", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
		@PositiveOrZero(message = "La version no puede ser negativa")
		Long expectedVersion) {

	public ReglaCommand comoComando() {
		return new ReglaCommand(planId, servicioId, practicaId, consultorioId, tipo, valor,
				vigenciaDesde, vigenciaHasta, limiteSesionesMensual);
	}
}
