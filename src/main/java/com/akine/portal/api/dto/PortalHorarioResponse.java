package com.akine.portal.api.dto;

import com.akine.scheduling.spi.HorarioLibre;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Un horario libre para reservar")
public record PortalHorarioResponse(Instant desde, Instant hasta, Long profesionalId, String profesionalNombre) {

	public static PortalHorarioResponse de(HorarioLibre h) {
		return new PortalHorarioResponse(h.desde(), h.hasta(), h.profesionalId(), h.profesionalNombre());
	}
}
