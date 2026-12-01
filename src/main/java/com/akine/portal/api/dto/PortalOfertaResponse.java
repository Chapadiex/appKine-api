package com.akine.portal.api.dto;

import com.akine.portal.application.TurnosDelPortalService.OfertaDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Un servicio que el paciente puede reservar desde el portal")
public record PortalOfertaResponse(long ofertaId, String nombre, long consultorioId, String consultorioNombre,
		String direccion, String timezone, int duracionMinutos) {

	public static PortalOfertaResponse de(OfertaDelPortal o) {
		return new PortalOfertaResponse(o.ofertaId(), o.nombre(), o.consultorioId(), o.consultorioNombre(),
				o.direccion(), o.timezone(), o.duracionMinutos());
	}
}
