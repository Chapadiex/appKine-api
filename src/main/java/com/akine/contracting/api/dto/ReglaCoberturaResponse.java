package com.akine.contracting.api.dto;

import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.spi.TipoDeCobertura;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Regla de cobertura: cuanto paga una obra social. Plan, practica y sede nulos "
		+ "valen para todos")
public record ReglaCoberturaResponse(

		@Schema(description = "Identificador de la regla", example = "501")
		long id,

		@Schema(description = "Obra social de la regla. No cambia", example = "31")
		long financiadorId,

		@Schema(description = "Plan puntual. Nulo = todos los planes", example = "88", nullable = true)
		Long planId,

		@Schema(description = "Nombre del plan", example = "210", nullable = true)
		String planNombre,

		@Schema(description = "Servicio al que se limita. Nulo = cualquier practica", example = "7",
				nullable = true)
		Long servicioId,

		@Schema(description = "Nombre del servicio", example = "Kinesiología y rehabilitación",
				nullable = true)
		String servicioNombre,

		@Schema(description = "Practica puntual. Nulo = todas", example = "412",
				nullable = true)
		Long practicaId,

		@Schema(description = "Nombre de la practica", example = "Hidrokinesia", nullable = true)
		String practicaNombre,

		@Schema(description = "Sede puntual. Nulo = todas las sedes", example = "20", nullable = true)
		Long consultorioId,

		@Schema(description = "Nombre de la sede", example = "Norte", nullable = true)
		String consultorioNombre,

		@Schema(description = "Tipo de cobertura")
		TipoDeCobertura tipo,

		@Schema(description = "Porcentaje (0 a 100) o monto fijo; nulo en TOTAL y NO_CUBRE",
				example = "15000.00", nullable = true)
		BigDecimal valor,

		@Schema(description = "Primer dia en que se aplica", example = "2026-01-01")
		LocalDate vigenciaDesde,

		@Schema(description = "Ultimo dia en que se aplica, INCLUSIVE. Nulo = sin fin", nullable = true)
		LocalDate vigenciaHasta,

		@Schema(description = "Si se aplica hoy. Las no vigentes no participan del calculo")
		boolean vigente,

		@Schema(description = "Version a reenviar para editar", example = "0")
		long version,

		@Schema(description = "Sesiones por mes que cubre a cada paciente con ese plan. Nulo = sin tope",
				example = "10", nullable = true)
		Integer limiteSesionesMensual) {

	public static ReglaCoberturaResponse de(ReglaView view) {
		return new ReglaCoberturaResponse(
				view.id(), view.financiadorId(), view.planId(), view.planNombre(), view.servicioId(),
				view.servicioNombre(), view.practicaId(), view.practicaNombre(), view.consultorioId(),
				view.consultorioNombre(), view.tipo(), view.valor(), view.vigenciaDesde(),
				view.vigenciaHasta(), view.vigente(), view.version(), view.limiteSesionesMensual());
	}
}
