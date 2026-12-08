package com.akine.organization.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * {@code ia_consumo_diario} e {@code ia_costo_oficial_diario}: el consumo estimado de IA de cada centro y el
 * costo oficial que informa Anthropic. Nada se borra.
 */
public interface IaConsumoRepositoryPort {

	/**
	 * Suma al consumo del centro en el dia, la funcion y el modelo, en una sola sentencia (sin perder sumas
	 * concurrentes). Suma {@code consultas} (1, o 0 para un paso previo de otra consulta). Un costo {@code null}
	 * (modelo sin precio) no pisa el acumulado.
	 */
	void sumar(long organizationId, LocalDate dia, String funcion, String modelo, int consultas, long tokensEntrada,
			long tokensSalida, long tokensCacheLeida, long tokensCacheEscrita, BigDecimal costoEstimadoUsd, Instant ahora);

	/** Consultas y costo estimado de cada centro entre {@code desde} (inclusive) y {@code hasta} (exclusive). */
	Map<Long, Total> totales(Collection<Long> organizationIds, LocalDate desde, LocalDate hasta);

	/** Una fila por mes y modelo, de todo el historial del centro. */
	List<FilaMensual> historial(long organizationId);

	/** Costo oficial de cada centro entre {@code desde} (inclusive) y {@code hasta} (exclusive); sin dato, no viene. */
	Map<Long, BigDecimal> oficialDelPeriodo(Collection<Long> organizationIds, LocalDate desde, LocalDate hasta);

	/** Costo oficial del centro por mes, de todo el historial. */
	Map<YearMonth, BigDecimal> oficialPorMes(long organizationId);

	/** Guarda o reemplaza el costo oficial del dia. */
	void guardarOficial(long organizationId, LocalDate dia, BigDecimal costoUsd, Instant ahora);

	/**
	 * @param costoEstimadoUsd suma de lo estimado; los modelos sin precio no suman
	 * @param modelosSinPrecio hay consumo de un modelo sin precio: la suma es un piso, no el total
	 */
	record Total(long consultas, BigDecimal costoEstimadoUsd, boolean modelosSinPrecio) {
		public static final Total VACIO = new Total(0, BigDecimal.ZERO, false);
	}

	record FilaMensual(YearMonth mes, String modelo, long consultas, BigDecimal costoEstimadoUsd) {
	}
}
