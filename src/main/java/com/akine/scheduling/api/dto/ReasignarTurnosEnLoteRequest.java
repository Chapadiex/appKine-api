package com.akine.scheduling.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Varios turnos de la sede a pasar a otro profesional, a la misma hora. */
@Schema(
		name = "ReasignarTurnosEnLote",
		description = "Turnos a pasar a otro profesional sin cambiar la hora, cada uno con la version que se leyo.")
public record ReasignarTurnosEnLoteRequest(

		@Schema(description = "Los turnos, de 1 a 200")
		@NotEmpty(message = "Los items del lote son obligatorios")
		@Size(max = 200, message = "Los items del lote no pueden superar los 200")
		List<@Valid @NotNull(message = "Un item del lote esta vacio") Item> items,

		@Schema(description = "Profesionales de destino (membership de la sede), en orden de preferencia. "
				+ "Cada turno queda con el primero que tiene lugar a esa hora. De 1 a 20.")
		@NotEmpty(message = "Los profesionales de destino son obligatorios")
		@Size(max = 20, message = "Los profesionales de destino no pueden superar los 20")
		List<@NotNull(message = "Un profesional de destino esta vacio")
				@Positive(message = "Un profesional de destino no es valido") Long> profesionalesDestino,

		@Schema(description = "Por que se pasan. **Obligatorio** (DP-04).", example = "Licencia del profesional")
		@NotBlank(message = "El motivo es obligatorio")
		@Size(max = 300, message = "El motivo no puede superar los 300 caracteres")
		String motivo) {

	@Schema(name = "TurnoAReasignarEnLote", description = "Un turno del lote")
	public record Item(

			@Schema(description = "Id del turno", example = "4100")
			@NotNull(message = "El turno es obligatorio")
			@Positive(message = "El turno no es valido")
			Long turnoId,

			@Schema(description = "Version que devolvio la ultima lectura del turno", example = "0")
			@NotNull(message = "La version esperada es obligatoria")
			@Min(value = 0, message = "La version esperada no puede ser negativa")
			Long expectedVersion) {
	}
}
