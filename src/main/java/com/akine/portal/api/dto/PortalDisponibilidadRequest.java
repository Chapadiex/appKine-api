package com.akine.portal.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

@Schema(description = "Horarios libres de un servicio. Las fechas se recortan a la ventana del centro")
public record PortalDisponibilidadRequest(
		@NotNull(message = "La oferta es obligatoria") Long ofertaId,
		@Schema(description = "Primer dia, en la fecha de la sede") LocalDate desde,
		@Schema(description = "Ultimo dia, incluido") LocalDate hasta,
		Long profesionalId,
		@Schema(description = "Sede donde se reserva. Obligatoria cuando el servicio es una práctica del centro, que vale en todas las sedes, y el centro tiene más de una sede activa (V86)") Long consultorioId) {
}
