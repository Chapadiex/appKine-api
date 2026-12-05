package com.akine.contracting.api.dto;

import com.akine.contracting.application.CoberturaViews.PracticaView;
import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.spi.TipoDeCobertura;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Una practica con su arancel, lo que paga la obra social y el coseguro. "
		+ "Coseguro = arancel − lo que paga la obra social; nunca negativo")
public record CoberturaPracticaResponse(

		@Schema(description = "Identificador de la practica", example = "412")
		long practicaId,

		@Schema(description = "Codigo de la practica", example = "KIN-03")
		String codigo,

		@Schema(description = "Nombre de la practica", example = "Hidrokinesia")
		String nombre,

		@Schema(description = "Si la practica es del centro. Las globales no se pueden renombrar")
		boolean propia,

		@Schema(description = "Servicio al que pertenece. Nulo si el arancel se cargo sin servicio",
				example = "7", nullable = true)
		Long servicioId,

		@Schema(description = "Nombre del servicio", example = "Kinesiología y rehabilitación",
				nullable = true)
		String servicioNombre,

		@Schema(description = "Arancel de la practica, el mismo en todas las sedes", example = "30000.00")
		BigDecimal arancel,

		@Schema(description = "ISO 4217", example = "ARS")
		String moneda,

		@Schema(description = "Version del arancel, a reenviar para editarlo", example = "0")
		long arancelVersion,

		@Schema(description = "Lo que paga la obra social sobre el arancel, de 0 a 100, aunque la regla "
				+ "sea de monto fijo", example = "50.00")
		BigDecimal porcentajeFinanciador,

		@Schema(description = "Lo que paga la obra social", example = "15000.00")
		BigDecimal pagaFinanciador,

		@Schema(description = "Lo que paga el paciente", example = "15000.00")
		BigDecimal coseguro,

		@Schema(description = "De donde sale el resultado", example = "EXCEPCION",
				allowableValues = {"PARTICULAR", "SIN_REGLA", "REGLA_GENERAL", "EXCEPCION", "EXCLUSION"})
		String origen,

		@Schema(description = "Etiqueta legible de la regla aplicada", example = "Excepción plan 210")
		String reglaAplicada,

		@Schema(description = "La regla aplicada. Nula en PARTICULAR y SIN_REGLA", nullable = true)
		ReglaAplicadaResponse regla) {

	@Schema(description = "La regla de cobertura que se aplico a una practica")
	public record ReglaAplicadaResponse(

			@Schema(description = "Identificador de la regla", example = "501")
			long id,

			@Schema(description = "Tipo de cobertura")
			TipoDeCobertura tipo,

			@Schema(description = "Porcentaje o monto fijo; nulo en TOTAL y NO_CUBRE", example = "80.00",
					nullable = true)
			BigDecimal valor,

			@Schema(description = "Primer dia en que se aplica", example = "2026-01-01")
			LocalDate vigenciaDesde,

			@Schema(description = "Ultimo dia en que se aplica, INCLUSIVE. Nulo = sin fin",
					nullable = true)
			LocalDate vigenciaHasta) {

		static ReglaAplicadaResponse de(ReglaView view) {
			return view == null ? null : new ReglaAplicadaResponse(
					view.id(), view.tipo(), view.valor(), view.vigenciaDesde(), view.vigenciaHasta());
		}
	}

	public static CoberturaPracticaResponse de(PracticaView view) {
		return new CoberturaPracticaResponse(
				view.practicaId(), view.codigo(), view.nombre(), view.propia(), view.servicioId(),
				view.servicioNombre(), view.arancel(), view.moneda(), view.arancelVersion(),
				view.porcentajeFinanciador(), view.pagaFinanciador(), view.coseguro(), view.origen(),
				view.reglaAplicada(), ReglaAplicadaResponse.de(view.regla()));
	}
}
