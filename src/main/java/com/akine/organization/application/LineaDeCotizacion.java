package com.akine.organization.application;

import com.akine.organization.domain.ConceptoDePrecio;

import java.math.BigDecimal;

/** Una linea del desglose de una cotizacion: lo que aporta un concepto al mensual. */
public record LineaDeCotizacion(ConceptoDePrecio concepto, String codigo, BigDecimal mensual) {
}
