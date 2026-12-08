package com.akine.portal.api.dto;

import com.akine.portal.application.TurnosDelPortalService.OfertaDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Un servicio que el paciente puede reservar desde el portal")
public record PortalOfertaResponse(long ofertaId, String nombre, long consultorioId, String consultorioNombre,

		@Schema(description = "Direccion de la sede en una linea; nula si la sede no la publica")
		String direccion,

		@Schema(description = "Latitud WGS84 de la sede; nula si la sede no publica su ubicacion",
				example = "-31.420083")
		BigDecimal latitud,

		@Schema(description = "Longitud WGS84 de la sede; nula si la sede no publica su ubicacion",
				example = "-64.188776")
		BigDecimal longitud,

		String timezone, int duracionMinutos) {

	public static PortalOfertaResponse de(OfertaDelPortal o) {
		return new PortalOfertaResponse(o.ofertaId(), o.nombre(), o.consultorioId(), o.consultorioNombre(),
				o.direccion(), o.latitud(), o.longitud(), o.timezone(), o.duracionMinutos());
	}
}
