package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.HuecoLiberadoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(
		name = "HuecoLiberado",
		description = "Un horario que libero una cancelacion, sigue libre y le sirve a alguien de la lista de espera.")
public record HuecoLiberadoResponse(
		@Schema(description = "El turno cancelado; con el se piden las coincidencias", example = "77") long turnoId,
		@Schema(example = "42") long ofertaId,
		@Schema(example = "Kinesiologia") String ofertaNombre,
		@Schema(example = "31") Long profesionalId,
		@Schema(example = "Gomez, Laura") String profesionalNombre,
		Instant inicio,
		Instant fin,
		@Schema(description = "Quien cancelo; nulo si no se declaro", allowableValues = {"PACIENTE", "PROFESIONAL", "INSTITUCION"})
		String origenCancelacion,
		Instant canceladoEn,
		@Schema(description = "Cuantas entradas activas de la lista aceptan este horario", example = "2") int enEspera) {

	public static HuecoLiberadoResponse de(HuecoLiberadoView vista) {
		return new HuecoLiberadoResponse(
				vista.turnoId(), vista.ofertaId(), vista.ofertaNombre(), vista.profesionalId(),
				vista.profesionalNombre(), vista.inicio(), vista.fin(), vista.origenCancelacion(),
				vista.canceladoEn(), vista.enEspera());
	}
}
