package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.PoliticaDeAgendaService.PoliticaDeAgendaView;
import io.swagger.v3.oas.annotations.media.Schema;

/** La politica de agenda de una sede. */
@Schema(name = "PoliticaDeAgenda", description = "Lo que la sede decide sobre su agenda.")
public record PoliticaDeAgendaResponse(

		@Schema(example = "20")
		long consultorioId,

		@Schema(description = "Sobreturnos que admite una misma franja. Ausente = sin tope; 0 = ninguno.",
				example = "2", nullable = true)
		Integer maxSobreturnosPorFranja,

		@Schema(description = "Version para el proximo cambio. 0 si nunca se guardo.", example = "1")
		long version) {

	public static PoliticaDeAgendaResponse de(PoliticaDeAgendaView view) {
		return new PoliticaDeAgendaResponse(view.consultorioId(), view.maxSobreturnosPorFranja(), view.version());
	}
}
