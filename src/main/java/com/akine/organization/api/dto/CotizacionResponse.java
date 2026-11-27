package com.akine.organization.api.dto;

import com.akine.organization.application.Cotizacion;
import com.akine.organization.domain.ConceptoDePrecio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Cuanto cuesta la contratacion del centro por una cantidad de meses. Pesos argentinos, "
		+ "IVA incluido")
public record CotizacionResponse(
		@Schema(description = "Meses cotizados", example = "6") int meses,
		@Schema(description = "Lo contratado, por mes", example = "65000.00") BigDecimal mensual,
		@Schema(description = "Mensual por los meses, sin descuento", example = "390000.00") BigDecimal subtotal,
		@Schema(description = "Porcentaje de descuento aplicado", example = "10.00") BigDecimal porcentajeDescuento,
		@Schema(description = "Lo que se descuenta", example = "39000.00") BigDecimal descuento,
		@Schema(description = "Lo que se cobra, a centavos", example = "351000.00") BigDecimal total,
		@Schema(description = "De donde sale el mensual") List<LineaResponse> desglose) {

	@Schema(description = "Lo que aporta un concepto al mensual")
	public record LineaResponse(
			@Schema(description = "Concepto", example = "PLAN") ConceptoDePrecio concepto,
			@Schema(description = "Plan, IA, o vacio para el segundo servicio", example = "BASE") String codigo,
			@Schema(description = "Pesos por mes", example = "30000.00") BigDecimal mensual) {
	}

	public static CotizacionResponse from(int meses, Cotizacion cotizacion) {
		return new CotizacionResponse(meses, cotizacion.mensual(), cotizacion.subtotal(),
				cotizacion.porcentajeDescuento(), cotizacion.descuento(), cotizacion.total(),
				cotizacion.desglose().stream()
						.map(l -> new LineaResponse(l.concepto(), l.codigo(), l.mensual()))
						.toList());
	}
}
