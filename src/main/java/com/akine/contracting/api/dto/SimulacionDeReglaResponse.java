package com.akine.contracting.api.dto;

import com.akine.contracting.application.CoberturaViews.SimulacionView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Vista previa de una regla de cobertura sin guardar")
public record SimulacionDeReglaResponse(

		@Schema(description = "La regla dicha de corrido",
				example = "OSDE plan 210 paga $ 15.000 fijos en Hidrokinesia.")
		String frase,

		@Schema(description = "Practica del ejemplo: la de la regla o la primera del servicio con "
				+ "arancel. Nula si el servicio no tiene ninguna", example = "412", nullable = true)
		Long practicaId,

		@Schema(description = "Nombre de la practica del ejemplo", example = "Hidrokinesia",
				nullable = true)
		String practicaNombre,

		@Schema(description = "Arancel del ejemplo", example = "30000.00", nullable = true)
		BigDecimal arancel,

		@Schema(description = "Lo que pagaria la obra social", example = "15000.00", nullable = true)
		BigDecimal pagaFinanciador,

		@Schema(description = "Lo que pagaria el paciente", example = "15000.00", nullable = true)
		BigDecimal coseguro,

		@Schema(description = "El monto fijo supera el arancel del ejemplo: la obra social paga hasta "
				+ "el arancel. Es un aviso, no bloquea")
		boolean superaElArancel) {

	public static SimulacionDeReglaResponse de(SimulacionView view) {
		return new SimulacionDeReglaResponse(view.frase(), view.practicaId(), view.practicaNombre(),
				view.arancel(), view.pagaFinanciador(), view.coseguro(), view.superaElArancel());
	}
}
