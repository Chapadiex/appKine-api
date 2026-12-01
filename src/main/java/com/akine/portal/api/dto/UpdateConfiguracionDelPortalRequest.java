package com.akine.portal.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Reemplazo completo de las reglas del portal, con la version leida")
public record UpdateConfiguracionDelPortalRequest(
		@NotNull(message = "Indica si el portal esta habilitado") Boolean habilitado,
		@NotNull(message = "Indica si se invita al dar de alta un paciente") Boolean invitarAlActivar,
		@NotNull(message = "La anticipacion minima es obligatoria")
		@Min(value = 0, message = "La anticipacion minima no puede ser negativa")
		@Max(value = 168, message = "La anticipacion minima no puede superar las 168 horas")
		Integer anticipacionMinimaHoras,
		@NotNull(message = "El plazo para cancelar es obligatorio")
		@Min(value = 0, message = "El plazo para cancelar no puede ser negativo")
		@Max(value = 168, message = "El plazo para cancelar no puede superar las 168 horas")
		Integer cancelacionHastaHoras,
		@NotNull(message = "El tope de turnos futuros es obligatorio")
		@Min(value = 1, message = "El tope de turnos futuros es al menos 1")
		@Max(value = 20, message = "El tope de turnos futuros no puede superar 20")
		Integer maxTurnosFuturos,
		@NotNull(message = "Los dias hacia adelante son obligatorios")
		@Min(value = 1, message = "Los dias hacia adelante son al menos 1")
		@Max(value = 180, message = "Los dias hacia adelante no pueden superar 180")
		Integer diasHaciaAdelante,
		@NotNull(message = "La lista de ofertas reservables es obligatoria (puede ir vacia)")
		@Size(max = 500, message = "Las ofertas reservables no pueden superar 500")
		List<@NotNull(message = "Las ofertas reservables no admiten nulos") Long> ofertasReservables,
		@Schema(description = "Version leida", example = "0")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
