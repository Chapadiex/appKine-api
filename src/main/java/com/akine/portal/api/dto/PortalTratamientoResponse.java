package com.akine.portal.api.dto;

import com.akine.portal.application.TratamientoYClasesDelPortalService.TratamientoDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Un tratamiento en curso, sin contenido clinico: numero, estado, avance y proximo turno")
public record PortalTratamientoResponse(int numeroCaso, String estado, List<PortalServicioDelPlanResponse> servicios,
		PortalTurnoResponse proximoTurno) {

	public static PortalTratamientoResponse de(TratamientoDelPortal t) {
		return new PortalTratamientoResponse(t.numeroCaso(), t.estado(),
				t.servicios().stream().map(s -> new PortalServicioDelPlanResponse(s.nombre(), s.realizadas(),
						s.planificadas())).toList(),
				t.proximoTurno() == null ? null : PortalTurnoResponse.de(t.proximoTurno()));
	}
}
