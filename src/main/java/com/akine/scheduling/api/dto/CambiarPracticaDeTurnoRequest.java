package com.akine.scheduling.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** La practica nueva del turno: la oferta individual de la sede que la presta. */
@Schema(
		name = "CambiarPracticaDeTurno",
		description = "La practica de la sede que pasa a tener el turno. Cambia la oferta y la practica juntas.")
public record CambiarPracticaDeTurnoRequest(

		@Schema(description = "Oferta individual de la misma sede (la practica habilitada en ella).", example = "12")
		@NotNull(message = "La oferta (practica de la sede) es obligatoria")
		Long ofertaId,

		@Schema(description = "Version que devolvio la ultima lectura del turno.", example = "0")
		@NotNull(message = "La version esperada es obligatoria")
		@Min(value = 0, message = "La version esperada no puede ser negativa")
		Long expectedVersion) {
}
