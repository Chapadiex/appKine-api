package com.akine.organization.api.dto;

import com.akine.organization.application.IaConsumoService.ConsumoDelMes;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * El consumo de IA de un mes. Con IA integrada trae el cupo y lo que depende de el; con cuenta propia solo el
 * consumo estimado (el centro paga directo a Anthropic: no hay cupo). Los montos son una ESTIMACION con los precios
 * configurados; el costo oficial, cuando existe, lo informa Anthropic.
 */
@Schema(name = "ConsumoDeIa")
public record ConsumoDeIaResponse(
		@Schema(description = "Mes (UTC) AAAA-MM", requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12")
		String mes,
		@Schema(description = "Consultas a Claude en el mes", requiredMode = Schema.RequiredMode.REQUIRED)
		long consultas,
		@Schema(description = "Costo estimado del mes en dolares", requiredMode = Schema.RequiredMode.REQUIRED,
				example = "7.5321")
		BigDecimal costoEstimadoUsd,
		@Schema(description = "true si hay consumo de un modelo sin precio configurado: el estimado es un piso")
		Boolean modelosSinPrecio,
		@Schema(description = "Costo oficial del mes que informa Anthropic, en dolares. Solo en la vista de plataforma y "
				+ "solo si la sincronizacion esta activa")
		BigDecimal costoOficialUsd,
		@Schema(description = "Cupo mensual en dolares. Solo IA integrada", example = "20.00")
		BigDecimal cupoUsd,
		@Schema(description = "Desde cuando rige el cupo; vacio si es el del despliegue. Solo IA integrada")
		Instant cupoVigenteDesde,
		@Schema(description = "Porcentaje del cupo consumido. Solo IA integrada", example = "37.7")
		BigDecimal porcentajeDelCupo,
		@Schema(description = "Paso el umbral de aviso (80 %). Solo IA integrada")
		Boolean superoAviso,
		@Schema(description = "Llego al cupo: la IA del centro esta detenida hasta el mes siguiente. Solo IA integrada")
		Boolean agotado,
		@Schema(description = "Consultas que quedan al costo promedio del mes. Solo IA integrada y con consultas en el mes")
		Long consultasRestantesEstimadas,
		@Schema(description = "Fecha en que se termina el cupo al ritmo actual; vacio si no se termina este mes. "
				+ "Solo IA integrada")
		LocalDate fechaEstimadaDeAgotamiento) {

	public static ConsumoDeIaResponse deLaPlataforma(ConsumoDelMes c) {
		return de(c, true);
	}

	/** Para el centro: sin costo oficial ni el detalle de modelos sin precio. */
	public static ConsumoDeIaResponse delCentro(ConsumoDelMes c) {
		return de(c, false);
	}

	private static ConsumoDeIaResponse de(ConsumoDelMes c, boolean plataforma) {
		if (c == null) {
			return null;
		}
		boolean incluida = c.cupoUsd() != null;
		return new ConsumoDeIaResponse(c.mes().toString(), c.consultas(), c.costoEstimadoUsd(),
				plataforma ? c.modelosSinPrecio() : null, plataforma ? c.costoOficialUsd() : null, c.cupoUsd(),
				c.cupoVigenteDesde(), c.porcentajeDelCupo(), incluida ? c.superoAviso() : null,
				incluida ? c.agotado() : null, c.consultasRestantesEstimadas(), c.fechaEstimadaDeAgotamiento());
	}
}
