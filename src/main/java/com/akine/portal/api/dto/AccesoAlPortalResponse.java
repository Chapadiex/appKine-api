package com.akine.portal.api.dto;

import com.akine.portal.application.AccesoAlPortalView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Acceso de una persona al portal del paciente, para su ficha")
public record AccesoAlPortalResponse(
		@Schema(description = "SIN_INVITAR, INVITADO, ACTIVO o REVOCADO") AccesoAlPortalView.Estado estado,
		@Schema(description = "Correo al que se invito, o el de la persona si todavia no se la invito") String email,
		Instant invitadoEn,
		Instant activoDesde,
		Instant revocadoEn,
		String revocadoMotivo,
		@Schema(description = "Por que todavia no se la puede invitar; nulo si se puede o ya tiene acceso")
		AccesoAlPortalView.MotivoSinInvitar motivoSinInvitar) {

	public static AccesoAlPortalResponse de(AccesoAlPortalView v) {
		return new AccesoAlPortalResponse(v.estado(), v.email(), v.invitadoEn(), v.activoDesde(), v.revocadoEn(),
				v.revocadoMotivo(), v.motivoSinInvitar());
	}
}
