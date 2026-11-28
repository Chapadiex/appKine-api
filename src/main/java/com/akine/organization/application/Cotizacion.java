package com.akine.organization.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Lo que cuesta una contratacion por {@code meses} meses. Precios finales, IVA incluido.
 *
 * @param mensual             suma de lo contratado, por mes
 * @param subtotal            {@code mensual x meses}
 * @param porcentajeDescuento el del mayor escalon {@code <= meses}; cero si no hay
 * @param descuento           {@code subtotal - total}, a centavos: el desglose suma justo
 * @param total               {@code subtotal - descuento}, a centavos HALF_UP: lo que se cobra
 */
public record Cotizacion(
		BigDecimal mensual,
		BigDecimal subtotal,
		BigDecimal porcentajeDescuento,
		BigDecimal descuento,
		BigDecimal total,
		List<LineaDeCotizacion> desglose) {

	public Cotizacion {
		desglose = List.copyOf(desglose);
	}
}
