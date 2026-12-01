package com.akine.portal.api.dto;

import com.akine.portal.application.TratamientoYClasesDelPortalService.InicioDelPortal;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Lo que el paciente ve al entrar al portal")
public record PortalInicioResponse(
		String nombre,
		String centro,
		PortalTurnoResponse proximoTurno,
		List<PortalTratamientoResponse> tratamientos,
		PortalInscripcionResponse proximaClase,
		@Schema(description = "Creditos de clases disponibles en pases vigentes") int creditosVigentes,
		@Schema(description = "Horas minimas entre la reserva y el turno") int anticipacionMinimaHoras,
		@Schema(description = "Hasta cuantas horas antes se cancela desde el portal") int cancelacionHastaHoras,
		@Schema(description = "Turnos futuros que se pueden tener reservados desde el portal") int maxTurnosFuturos,
		@Schema(description = "Dias hacia adelante que se pueden reservar") int diasHaciaAdelante) {

	public static PortalInicioResponse de(InicioDelPortal i) {
		return new PortalInicioResponse(i.nombre(), i.centro(),
				i.proximoTurno() == null ? null : PortalTurnoResponse.de(i.proximoTurno()),
				i.tratamientos().stream().map(PortalTratamientoResponse::de).toList(),
				i.proximaClase() == null ? null : PortalInscripcionResponse.de(i.proximaClase()),
				i.creditosVigentes(), i.anticipacionMinimaHoras(), i.cancelacionHastaHoras(), i.maxTurnosFuturos(),
				i.diasHaciaAdelante());
	}
}
