package com.akine.organization.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Un precio mensual en dolares, final (IVA incluido). Inmutable: cambiarlo es cargar otra fila con
 * otro {@code vigenteDesde}. Se cobra en pesos con el {@link TipoDeCambio} vigente.
 *
 * @param codigo    plan en {@code PLAN}, {@code IA} en {@code ADICIONAL}
 * @param servicios combinacion de servicios en {@code PLAN}; {@code null} en {@code ADICIONAL}
 */
public record Precio(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios,
		BigDecimal montoMensual, Instant vigenteDesde) {
}
