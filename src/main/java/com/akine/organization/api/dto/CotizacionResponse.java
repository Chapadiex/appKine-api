package com.akine.organization.api.dto;

import com.akine.organization.application.Cotizacion;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Cuanto cuesta la contratacion del centro por una cantidad de meses. Montos en dolares, "
		+ "IVA incluido; se paga totalArs en pesos al tipo de cambio arsPorUsd")
public record CotizacionResponse(
		@Schema(description = "Meses cotizados", example = "12") int meses,
		@Schema(description = "Lo contratado, por mes, en dolares", example = "80.00") BigDecimal mensualUsd,
		@Schema(description = "Mensual por los meses, sin descuento, en dolares", example = "960.00")
		BigDecimal subtotalUsd,
		@Schema(description = "Porcentaje de descuento aplicado", example = "15.00") BigDecimal porcentajeDescuento,
		@Schema(description = "Lo que se descuenta, en dolares", example = "144.00") BigDecimal descuentoUsd,
		@Schema(description = "Total en dolares, a centavos", example = "816.00") BigDecimal totalUsd,
		@Schema(description = "Tipo de cambio vigente: pesos por dolar", example = "1200.00") BigDecimal arsPorUsd,
		@Schema(description = "Desde cuando rige ese tipo de cambio", example = "2026-11-28T12:00:00Z")
		Instant tipoDeCambioDesde,
		@Schema(description = "Lo que se paga en pesos (totalUsd x arsPorUsd), a centavos", example = "979200.00")
		BigDecimal totalArs,
		@Schema(description = "De donde sale el mensual") List<LineaResponse> desglose) {

	@Schema(description = "Lo que aporta un concepto al mensual, en dolares")
	public record LineaResponse(
			@Schema(description = "Concepto", example = "PLAN") ConceptoDePrecio concepto,
			@Schema(description = "Plan en PLAN, IA en ADICIONAL", example = "CRECIMIENTO") String codigo,
			@Schema(description = "Combinacion de servicios en PLAN; nula en ADICIONAL", example = "AMBOS",
					nullable = true)
			CombinacionDeServicios servicios,
			@Schema(description = "Dolares por mes", example = "65.00") BigDecimal mensualUsd) {
	}

	public static CotizacionResponse from(int meses, Cotizacion c) {
		return new CotizacionResponse(meses, c.mensualUsd(), c.subtotalUsd(), c.porcentajeDescuento(),
				c.descuentoUsd(), c.totalUsd(), c.arsPorUsd(), c.tipoDeCambioDesde(), c.totalArs(),
				c.desglose().stream()
						.map(l -> new LineaResponse(l.concepto(), l.codigo(), l.servicios(), l.mensualUsd()))
						.toList());
	}
}
