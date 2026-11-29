package com.akine.scheduling.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Pasar a la sala de espera: la version leida y, si hace falta, la excepcion al cobro previo. */
@Schema(
		name = "PasarAEspera",
		description = "Paso a la sala de espera. `motivoSinCobro` solo hace falta cuando el centro "
				+ "exige el cobro previo y se decide pasar igual.")
public record PasarAEsperaRequest(

		@Schema(
				description = "Version que devolvio la ultima lectura de la recepcion. Si otro "
						+ "operador la movio entre medio, la transicion se rechaza con 409.",
				example = "1")
		@NotNull(message = "La version esperada es obligatoria")
		@Min(value = 0, message = "La version esperada no puede ser negativa")
		Long expectedVersion,

		@Schema(
				description = "Por que se pasa sin cobrar, cuando el cobro previo es obligatorio. "
						+ "Exige `consultorio:manage` y queda en el historial de la recepcion. Se "
						+ "ignora si no hay cobro pendiente.",
				example = "Paga al salir: viene con el acompanante")
		@Size(max = 200, message = "El motivo admite hasta 200 caracteres")
		String motivoSinCobro) {
}
