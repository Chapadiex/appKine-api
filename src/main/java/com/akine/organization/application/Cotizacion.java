package com.akine.organization.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Lo que cuesta una contratacion por {@code meses} meses (28/11/2026, spec §16.2). Precios finales,
 * IVA incluido, en dolares; se cobra {@code totalArs} en pesos.
 *
 * @param mensualUsd          suma de lo contratado, por mes, en dolares
 * @param subtotalUsd         {@code mensualUsd x meses}
 * @param porcentajeDescuento el del mayor escalon {@code <= meses}; cero si no hay
 * @param descuentoUsd        {@code subtotalUsd - totalUsd}, a centavos: el desglose suma justo
 * @param totalUsd            {@code subtotalUsd - descuentoUsd}, a centavos HALF_UP
 * @param arsPorUsd           tipo de cambio vigente
 * @param tipoDeCambioDesde   desde cuando rige ese tipo de cambio
 * @param totalArs            {@code totalUsd x arsPorUsd}, a centavos HALF_UP: lo que se cobra
 */
public record Cotizacion(
		BigDecimal mensualUsd,
		BigDecimal subtotalUsd,
		BigDecimal porcentajeDescuento,
		BigDecimal descuentoUsd,
		BigDecimal totalUsd,
		List<LineaDeCotizacion> desglose,
		BigDecimal arsPorUsd,
		Instant tipoDeCambioDesde,
		BigDecimal totalArs) {

	public Cotizacion {
		desglose = List.copyOf(desglose);
	}
}
