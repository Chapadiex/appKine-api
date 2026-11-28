package com.akine.organization.application;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;

import java.math.BigDecimal;

/**
 * Una linea del desglose de una cotizacion: lo que aporta un concepto al mensual, en dolares.
 *
 * @param servicios combinacion de servicios en {@code PLAN}; {@code null} en {@code ADICIONAL}
 */
public record LineaDeCotizacion(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios,
		BigDecimal mensualUsd) {
}
