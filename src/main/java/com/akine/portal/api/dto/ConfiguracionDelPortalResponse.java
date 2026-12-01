package com.akine.portal.api.dto;

import com.akine.portal.application.ConfiguracionDelPortalView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Reglas del portal del paciente del centro")
public record ConfiguracionDelPortalResponse(
		@Schema(description = "Version para el control optimista; 0 si el centro nunca lo configuro") long version,
		@Schema(description = "Si los pacientes pueden entrar al portal") boolean habilitado,
		@Schema(description = "Si al dar de alta un paciente con correo y documento se lo invita solo") boolean invitarAlActivar,
		@Schema(description = "Horas minimas entre la reserva y el turno", example = "2") int anticipacionMinimaHoras,
		@Schema(description = "Hasta cuantas horas antes del turno el paciente puede cancelar", example = "24") int cancelacionHastaHoras,
		@Schema(description = "Turnos futuros reservados desde el portal que un paciente puede tener a la vez", example = "3") int maxTurnosFuturos,
		@Schema(description = "Cuantos dias hacia adelante puede reservar", example = "30") int diasHaciaAdelante,
		@Schema(description = "Ofertas que el paciente puede reservar desde el portal") List<Long> ofertasReservables,
		@Schema(description = "Ofertas individuales activas del centro, para elegir cuales son reservables")
		List<OfertaElegibleDelPortalResponse> ofertasElegibles) {

	public static ConfiguracionDelPortalResponse de(ConfiguracionDelPortalView v) {
		return new ConfiguracionDelPortalResponse(v.version(), v.habilitado(), v.invitarAlActivar(),
				v.anticipacionMinimaHoras(), v.cancelacionHastaHoras(), v.maxTurnosFuturos(),
				v.diasHaciaAdelante(), v.ofertasReservables().stream().sorted().toList(),
				v.ofertasElegibles().stream()
						.map(o -> new OfertaElegibleDelPortalResponse(o.ofertaId(), o.nombre(), o.consultorioNombre()))
						.toList());
	}
}
