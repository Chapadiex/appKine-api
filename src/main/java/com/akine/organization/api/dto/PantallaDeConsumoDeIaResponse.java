package com.akine.organization.api.dto;

import com.akine.organization.application.IaConsumoService.PantallaDeConsumo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/** Consumo de IA del mes de todos los clientes con IA integrada. Los de cuenta propia no aparecen. */
@Schema(name = "PantallaDeConsumoDeIa")
public record PantallaDeConsumoDeIaResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12") String mes,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ClienteDeIa> clientes,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Totales totales) {

	@Schema(name = "ClienteDeIa")
	public record ClienteDeIa(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long organizationId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String nombre,
			@Schema(description = "ACTIVO, CERCA_DEL_CUPO (80 % o mas), CUPO_AGOTADO o FALTA_LA_CLAVE",
					requiredMode = Schema.RequiredMode.REQUIRED,
					allowableValues = {"ACTIVO", "CERCA_DEL_CUPO", "CUPO_AGOTADO", "FALTA_LA_CLAVE"})
			String estado,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long consultas,
			@Schema(description = "Estimado en dolares", requiredMode = Schema.RequiredMode.REQUIRED)
			BigDecimal costoEstimadoUsd,
			@Schema(description = "Oficial de Anthropic, si hay") BigDecimal costoOficialUsd,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal cupoUsd,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal porcentajeDelCupo) {
	}

	@Schema(name = "TotalesDeIa")
	public record Totales(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long consultas,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal costoEstimadoUsd,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal costoOficialUsd,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal cupoUsd) {
	}

	public static PantallaDeConsumoDeIaResponse de(PantallaDeConsumo p) {
		return new PantallaDeConsumoDeIaResponse(p.mes().toString(), p.clientes().stream()
				.map(c -> new ClienteDeIa(c.organizationId(), c.nombre(), c.estado().name(), c.consultas(),
						c.costoEstimadoUsd(), c.costoOficialUsd(), c.cupoUsd(), c.porcentajeDelCupo())).toList(),
				new Totales(p.consultas(), p.costoEstimadoUsd(), p.costoOficialUsd(), p.cupoUsd()));
	}
}
