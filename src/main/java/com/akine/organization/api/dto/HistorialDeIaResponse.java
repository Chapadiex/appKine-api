package com.akine.organization.api.dto;

import com.akine.organization.application.IaConsumoService.PaginaDeHistorial;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/** El historial mensual de IA de un centro con IA integrada, del mes mas reciente al mas viejo. Nada se borra. */
@Schema(name = "HistorialDeIa")
public record HistorialDeIaResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<MesDeIa> content,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int page,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int size,
		@Schema(description = "Meses con consumo o costo oficial", requiredMode = Schema.RequiredMode.REQUIRED)
		long totalElements) {

	@Schema(name = "MesDeIa")
	public record MesDeIa(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12") String mes,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long consultas,
			@Schema(description = "Estimado del mes en dolares", requiredMode = Schema.RequiredMode.REQUIRED)
			BigDecimal costoEstimadoUsd,
			@Schema(description = "Costo oficial de Anthropic del mes, si hay") BigDecimal costoOficialUsd,
			@Schema(description = "Cupo que regia al terminar el mes", requiredMode = Schema.RequiredMode.REQUIRED)
			BigDecimal cupoUsd,
			@Schema(description = "Porcentaje del cupo usado", requiredMode = Schema.RequiredMode.REQUIRED)
			BigDecimal porcentajeDelCupo,
			@Schema(description = "El mes por modelo", requiredMode = Schema.RequiredMode.REQUIRED)
			List<ModeloDeIa> modelos) {
	}

	@Schema(name = "ModeloDeIa")
	public record ModeloDeIa(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "claude-sonnet-5-5") String modelo,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long consultas,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal costoEstimadoUsd) {
	}

	public static HistorialDeIaResponse de(PaginaDeHistorial p) {
		return new HistorialDeIaResponse(p.meses().stream().map(m -> new MesDeIa(m.mes().toString(), m.consultas(),
				m.costoEstimadoUsd(), m.costoOficialUsd(), m.cupoUsd(), m.porcentajeDelCupo(),
				m.modelos().stream().map(x -> new ModeloDeIa(x.modelo(), x.consultas(), x.costoEstimadoUsd())).toList()))
				.toList(), p.page(), p.size(), p.total());
	}
}
