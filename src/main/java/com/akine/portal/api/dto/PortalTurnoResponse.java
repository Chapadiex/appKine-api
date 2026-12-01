package com.akine.portal.api.dto;

import com.akine.portal.application.TurnosDelPortalService.TurnoDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Un turno del paciente, visto desde el portal")
public record PortalTurnoResponse(
		long id,
		long consultorioId,
		String consultorioNombre,
		@Schema(description = "Direccion publica de la sede, si la publica") String direccion,
		@Schema(description = "Zona horaria de la sede: la hora se muestra en esta zona",
				example = "America/Argentina/Cordoba") String timezone,
		long ofertaId,
		String ofertaNombre,
		String profesionalNombre,
		Instant inicio,
		Instant fin,
		@Schema(description = "RESERVADO, CONFIRMADO, CANCELADO o AUSENTE") String estado,
		@Schema(description = "PORTAL si lo reservo el propio paciente") String origen,
		@Schema(description = "Si todavia se puede cancelar desde el portal") boolean cancelable,
		@Schema(description = "Hasta cuando se puede cancelar desde el portal") Instant cancelableHasta) {

	public static PortalTurnoResponse de(TurnoDelPortal t) {
		var x = t.turno();
		return new PortalTurnoResponse(x.id(), x.consultorioId(), x.consultorioNombre(), x.direccion(), x.timezone(),
				x.ofertaId(), x.ofertaNombre(), x.profesionalNombre(), x.inicio(), x.fin(), x.estado(), x.origen(),
				t.cancelable(), t.cancelableHasta());
	}
}
