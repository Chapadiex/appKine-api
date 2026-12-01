package com.akine.portal.api.dto;

import com.akine.portal.application.TratamientoYClasesDelPortalService.ClasesDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Clases del paciente: proximas inscripciones, asistencias de los ultimos 90 dias y pases")
public record PortalClasesResponse(List<PortalInscripcionResponse> inscripciones,
		List<PortalAsistenciaResponse> asistencias, List<PortalPaseResponse> pases) {

	public static PortalClasesResponse de(ClasesDelPortal c) {
		return new PortalClasesResponse(c.inscripciones().stream().map(PortalInscripcionResponse::de).toList(),
				c.asistencias().stream().map(PortalAsistenciaResponse::de).toList(),
				c.pases().stream().map(PortalPaseResponse::de).toList());
	}
}
