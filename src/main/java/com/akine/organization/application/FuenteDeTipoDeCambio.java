package com.akine.organization.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * De donde se trae de internet el tipo de cambio (06/12/2026): el dolar oficial del Banco Nacion,
 * precio de venta. El adaptador vive en {@code infrastructure}; con la consulta apagada en el
 * despliegue responde {@link TipoDeCambioNoDisponibleException}.
 */
public interface FuenteDeTipoDeCambio {

	/**
	 * La cotizacion publicada ahora.
	 *
	 * @throws TipoDeCambioNoDisponibleException si la fuente no responde, responde algo que no se
	 *                                           entiende o esta apagada
	 */
	CotizacionPublicada consultar();

	/**
	 * Lo que publica la fuente.
	 *
	 * @param arsPorUsd   pesos por dolar, precio de venta
	 * @param publicadaEn cuando la actualizo la fuente; {@code null} si no lo dice
	 * @param fuente      nombre legible, para la pantalla y la auditoria
	 */
	record CotizacionPublicada(BigDecimal arsPorUsd, Instant publicadaEn, String fuente) {
	}
}
