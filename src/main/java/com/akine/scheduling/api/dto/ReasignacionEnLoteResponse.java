package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.ReasignacionEnLoteService.ResultadoDeItem;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** El resultado de una reasignacion en lote, item por item. */
@Schema(
		name = "ReasignacionEnLote",
		description = "Que paso con cada turno del lote. Un turno sin lugar o rechazado no se toca ni deshace los demas.")
public record ReasignacionEnLoteResponse(

		@Schema(description = "Cuantos quedaron con otro profesional", example = "4")
		int reasignados,

		@Schema(description = "Cuantos no tuvieron lugar con ningun profesional de destino", example = "1")
		int sinLugar,

		@Schema(description = "Cuantos se rechazaron por otro motivo", example = "0")
		int rechazados,

		@Schema(description = "Un resultado por turno, en el orden del pedido; un id repetido aparece una vez")
		List<ResultadoResponse> resultados) {

	@Schema(name = "ResultadoDeReasignacionEnLote", description = "Lo que paso con un turno del lote")
	public record ResultadoResponse(

			@Schema(example = "4100")
			long turnoId,

			@Schema(
					description = "REASIGNADO: quedo con otro profesional, a la misma hora. SIN_LUGAR: ningun "
							+ "profesional de destino puede a esa hora; el turno no se toco. RECHAZADO: no se "
							+ "movio por otro motivo; ver problemType.",
					allowableValues = {"REASIGNADO", "SIN_LUGAR", "RECHAZADO"},
					example = "REASIGNADO")
			String resultado,

			@Schema(description = "Solo en REASIGNADO: el profesional que lo tenia", example = "71")
			Long profesionalAnteriorId,

			@Schema(description = "En SIN_LUGAR, el del ultimo profesional probado (slot-no-disponible, "
					+ "slot-completo, recurso-ocupado). En RECHAZADO, el que habria recibido la reprogramacion "
					+ "suelta (not-found, forbidden, turno-con-atencion, turno-transicion-no-permitida, "
					+ "concurrent-modification, validation-error)")
			String problemType,

			@Schema(description = "En SIN_LUGAR y RECHAZADO: explicacion legible")
			String detalle,

			@Schema(description = "El turno despues del intento. Ausente si no existe en la sede")
			TurnoResponse turno,

			@Schema(description = "Solo en REASIGNADO: que paso con el aviso al paciente")
			AvisoAlPacienteResponse aviso) {
	}

	public static ReasignacionEnLoteResponse de(List<ResultadoDeItem> resultados) {
		int reasignados = (int) resultados.stream().filter(ResultadoDeItem::ok).count();
		int sinLugar = (int) resultados.stream().filter(r -> "SIN_LUGAR".equals(r.resultado())).count();
		return new ReasignacionEnLoteResponse(reasignados, sinLugar, resultados.size() - reasignados - sinLugar,
				resultados.stream()
						.map(r -> new ResultadoResponse(r.turnoId(), r.resultado(), r.profesionalAnteriorId(),
								r.problemType(), r.detalle(),
								r.turno() == null ? null : TurnoResponse.de(r.turno()),
								AvisoAlPacienteResponse.de(r.aviso())))
						.toList());
	}
}
