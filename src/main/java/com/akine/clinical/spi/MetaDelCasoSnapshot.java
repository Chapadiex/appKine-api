package com.akine.clinical.spi;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Una meta viva de un caso, tal como la lee otro modulo (el calculo de la evolucion).
 *
 * @param valor         valor buscado, en la unidad de la medida
 * @param fechaObjetivo para cuando se busca, o {@code null}
 */
public record MetaDelCasoSnapshot(
		long id,
		long casoId,
		long definicionId,
		LadoDeLaMedida lateralidad,
		BigDecimal valor,
		LocalDate fechaObjetivo,
		Instant creadaEn) {
}
