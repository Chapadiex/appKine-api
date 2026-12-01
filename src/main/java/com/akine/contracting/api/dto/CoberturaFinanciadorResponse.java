package com.akine.contracting.api.dto;

import com.akine.contracting.application.CoberturaViews.FinanciadorView;
import com.akine.contracting.application.CoberturaViews.PlanView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Obra social o prepaga con sus planes y la cantidad de reglas de cobertura")
public record CoberturaFinanciadorResponse(

		@Schema(description = "Identificador del financiador", example = "31")
		long id,

		@Schema(description = "Nombre", example = "OSDE")
		String nombre,

		@Schema(description = "Tipo de financiador", example = "PREPAGA")
		String tipo,

		@Schema(description = "Planes activos, por nombre")
		List<CoberturaPlanResponse> planes,

		@Schema(description = "Cantidad de reglas cargadas, vigentes o no", example = "4")
		int reglas) {

	@Schema(description = "Plan de una obra social en la pantalla Coberturas")
	public record CoberturaPlanResponse(

			@Schema(description = "Identificador del plan", example = "88")
			long id,

			@Schema(description = "Nombre del plan", example = "210")
			String nombre,

			@Schema(description = "Si el plan tiene hoy una regla de cobertura propia vigente")
			boolean conExcepcion) {

		static CoberturaPlanResponse de(PlanView view) {
			return new CoberturaPlanResponse(view.id(), view.nombre(), view.conExcepcion());
		}
	}

	public static CoberturaFinanciadorResponse de(FinanciadorView view) {
		return new CoberturaFinanciadorResponse(view.id(), view.nombre(), view.tipo(),
				view.planes().stream().map(CoberturaPlanResponse::de).toList(), view.reglas());
	}
}
