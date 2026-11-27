package com.akine.organization.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Un precio mensual, final (IVA incluido). Inmutable: cambiarlo es cargar otra fila con otro
 * {@code vigenteDesde}.
 *
 * @param codigo plan en {@code PLAN}, {@code IA} en {@code ADICIONAL}, {@code null} en {@code SEGUNDO_SERVICIO}
 */
public record Precio(ConceptoDePrecio concepto, String codigo, BigDecimal montoMensual, Instant vigenteDesde) {
}
