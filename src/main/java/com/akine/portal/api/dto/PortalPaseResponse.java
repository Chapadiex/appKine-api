package com.akine.portal.api.dto;

import com.akine.activity.spi.ActividadDePersona.PaseDePersona;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "Un pase o abono del paciente")
public record PortalPaseResponse(long id, String nombre, String tipo, int creditosDisponibles, LocalDate vigenciaHasta,
		String estado, @Schema(description = "Si hoy cubre una clase") boolean vigente) {

	public static PortalPaseResponse de(PaseDePersona p) {
		return new PortalPaseResponse(p.id(), p.nombre(), p.tipo(), p.creditosDisponibles(), p.vigenciaHasta(),
				p.estado(), p.vigente());
	}
}
