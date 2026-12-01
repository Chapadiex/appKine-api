package com.akine.portal.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Un servicio del plan de tratamiento: cuantas sesiones se hicieron de cuantas")
public record PortalServicioDelPlanResponse(String nombre, int realizadas, int planificadas) {
}
