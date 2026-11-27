package com.akine.organization.domain;

import java.math.BigDecimal;
import java.time.Instant;

/** Un escalon de descuento: desde {@code mesesDesde} meses pagados juntos, {@code porcentaje} por ciento. */
public record DescuentoPorMeses(int mesesDesde, BigDecimal porcentaje, Instant vigenteDesde) {
}
