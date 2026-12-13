package com.akine.encounter.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Los valores de las actividades del caso en la sesion, completos (0.239.0)")
public record ActividadesDeLaSesionRequest(

		@Schema(description = "Lista completa: la actividad que no viene pierde su valor en esta "
				+ "sesion. Vacia borra todos. A lo sumo 3, una por actividad",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "Los valores de las actividades son obligatorios")
		@Size(max = 3, message = "Una sesion lleva a lo sumo 3 valores de actividades")
		@Valid
		List<ValorDeActividadRequest> valores) {
}
