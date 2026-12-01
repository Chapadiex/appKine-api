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
		@NotNull Boolean habilitado,
		@NotNull Boolean invitarAlActivar,
		@NotNull @Min(0) @Max(168) Integer anticipacionMinimaHoras,
		@NotNull @Min(0) @Max(168) Integer cancelacionHastaHoras,
		@NotNull @Min(1) @Max(20) Integer maxTurnosFuturos,
		@NotNull @Min(1) @Max(180) Integer diasHaciaAdelante,
		@NotNull @Size(max = 500) List<@NotNull Long> ofertasReservables,
		@Schema(description = "Version leida", example = "0")
		@NotNull(message = "La version es obligatoria") @PositiveOrZero Long version) {
}
