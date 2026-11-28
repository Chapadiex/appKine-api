package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.AvisoAlPaciente;
import io.swagger.v3.oas.annotations.media.Schema;

/** Que paso con el aviso al paciente de un turno cancelado o movido en lote. */
@Schema(
		name = "AvisoAlPaciente",
		description = "El aviso sale por correo. Sin correo en la ficha no se avisa: la recepcion tiene "
				+ "que llamar, y para eso viaja el telefono.")
public record AvisoAlPacienteResponse(
		@Schema(
				description = "ENCOLADO: el correo quedo en la cola de envio. SIN_CORREO: la ficha no tiene "
						+ "correo y no se aviso.",
				allowableValues = {"ENCOLADO", "SIN_CORREO"},
				example = "SIN_CORREO")
		String estado,
		@Schema(description = "Solo en SIN_CORREO: el telefono de la ficha. Ausente si tampoco tiene",
				example = "3515550101")
		String telefono) {

	public static AvisoAlPacienteResponse de(AvisoAlPaciente aviso) {
		return aviso == null ? null : new AvisoAlPacienteResponse(aviso.estado(), aviso.telefono());
	}
}
