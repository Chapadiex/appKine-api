package com.akine.portal.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

@Schema(description = "Reserva de un turno por el paciente")
public record PortalReservaRequest(
		@NotNull(message = "La oferta es obligatoria") Long ofertaId,
		@NotNull(message = "El inicio del turno es obligatorio") Instant inicio,
		@Schema(description = "Profesional del horario elegido, como vino en la disponibilidad") Long profesionalId,
		@Schema(description = "Sede donde se reserva, como vino en el listado de servicios. Obligatoria cuando el servicio es una práctica del centro y el centro tiene más de una sede activa (V86)") Long consultorioId) {
}
