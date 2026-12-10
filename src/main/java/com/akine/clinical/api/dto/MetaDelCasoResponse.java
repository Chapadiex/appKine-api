package com.akine.clinical.api.dto;

import com.akine.clinical.application.MetaDelCasoView;
import com.akine.clinical.spi.LadoDeLaMedida;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "Una meta viva del caso (0.239.0)")
public record MetaDelCasoResponse(

		@Schema(example = "5")
		long id,

		@Schema(example = "17")
		long casoId,

		@Schema(description = "Medida del catalogo", example = "12")
		long definicionId,

		@Schema(description = "Codigo de la medida", example = "GONIO_RODILLA_FLEX")
		String definicionCodigo,

		@Schema(description = "Nombre de la medida", example = "Flexión de rodilla")
		String definicionNombre,

		@Schema(description = "Unidad de la medida", example = "°")
		String unidad,

		@Schema(example = "DERECHA")
		LadoDeLaMedida lateralidad,

		@Schema(description = "Valor buscado", example = "120")
		BigDecimal valor,

		@Schema(description = "Para cuando se busca. Ausente si no se fijo", example = "2027-01-15")
		LocalDate fechaObjetivo,

		@Schema(description = "Cuenta que la registro", example = "11")
		long creadaPor,

		@Schema(description = "Cuando se registro, en UTC")
		Instant creadaEn,

		@Schema(description = "Devolvela al editar", example = "0")
		long version) {

	public static MetaDelCasoResponse from(MetaDelCasoView vista) {
		return new MetaDelCasoResponse(vista.id(), vista.casoId(), vista.definicionId(),
				vista.definicionCodigo(), vista.definicionNombre(), vista.unidad(),
				vista.lateralidad(), vista.valor(), vista.fechaObjetivo(), vista.creadaPor(),
				vista.creadaEn(), vista.version());
	}
}
