package com.akine.scheduling.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** La politica de agenda que se quiere dejar en la sede. */
@Schema(name = "CambiarPoliticaDeAgenda", description = "La politica de agenda de la sede, completa.")
public record PoliticaDeAgendaRequest(

		@Schema(description = "Sobreturnos que admite una misma franja. Ausente = sin tope; 0 = ninguno.",
				example = "2", nullable = true)
		@Min(value = 0, message = "El tope de sobreturnos no puede ser negativo")
		@Max(value = 20, message = "El tope de sobreturnos no puede superar los 20")
		Integer maxSobreturnosPorFranja,

		@Schema(description = "Version que devolvio la ultima lectura (0 si nunca se guardo)", example = "0")
		@NotNull(message = "La version esperada es obligatoria")
		@Min(value = 0, message = "La version esperada no puede ser negativa")
		Long expectedVersion) {
}
