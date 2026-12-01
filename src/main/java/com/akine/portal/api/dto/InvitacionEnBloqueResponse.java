package com.akine.portal.api.dto;

import com.akine.portal.application.InvitacionEnBloqueService.PedidoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Pedido de invitar a todos los pacientes vigentes del centro")
public record InvitacionEnBloqueResponse(
		long id,
		@Schema(description = "EN_CURSO o TERMINADO") String estado,
		int invitados,
		@Schema(description = "Pacientes sin correo cargado") int salteadosSinEmail,
		@Schema(description = "Pacientes sin documento cargado") int salteadosSinDocumento,
		@Schema(description = "Pacientes con un correo que ya tiene acceso al centro") int salteadosOtros,
		Instant iniciadoEn,
		Instant terminadoEn) {

	public static InvitacionEnBloqueResponse de(PedidoView p) {
		return new InvitacionEnBloqueResponse(p.id(), p.estado(), p.invitados(), p.salteadosSinEmail(),
				p.salteadosSinDocumento(), p.salteadosOtros(), p.iniciadoEn(), p.terminadoEn());
	}
}
