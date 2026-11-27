package com.akine.organization.api.dto;

import com.akine.organization.application.PrecioService.PreciosVigentes;
import com.akine.organization.domain.ConceptoDePrecio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Precios mensuales y escalones de descuento de la suscripcion. Pesos argentinos, "
		+ "precios finales con IVA incluido. Listas vacias si todavia no se cargaron")
public record PreciosVigentesResponse(
		@Schema(description = "Precios mensuales") List<PrecioResponse> precios,
		@Schema(description = "Escalones de descuento por cantidad de meses, de menor a mayor")
		List<EscalonDeDescuentoResponse> escalones) {

	@Schema(description = "Un precio mensual")
	public record PrecioResponse(
			@Schema(description = "Que se cobra", example = "PLAN") ConceptoDePrecio concepto,
			@Schema(description = "Plan, IA, o vacio para el segundo servicio", example = "BASE") String codigo,
			@Schema(description = "Pesos por mes, IVA incluido", example = "30000.00") BigDecimal montoMensual,
			@Schema(description = "Desde cuando rige", example = "2026-12-01T03:00:00Z") Instant vigenteDesde) {
	}

	@Schema(description = "Un escalon de descuento")
	public record EscalonDeDescuentoResponse(
			@Schema(description = "Desde cuantos meses aplica", example = "6") int mesesDesde,
			@Schema(description = "Porcentaje de descuento", example = "10.00") BigDecimal porcentaje,
			@Schema(description = "Desde cuando rige", example = "2026-12-01T03:00:00Z") Instant vigenteDesde) {
	}

	public static PreciosVigentesResponse from(PreciosVigentes vigentes) {
		return new PreciosVigentesResponse(
				vigentes.precios().stream()
						.map(p -> new PrecioResponse(p.concepto(), p.codigo(), p.montoMensual(), p.vigenteDesde()))
						.toList(),
				vigentes.escalones().stream()
						.map(e -> new EscalonDeDescuentoResponse(e.mesesDesde(), e.porcentaje(), e.vigenteDesde()))
						.toList());
	}
}
