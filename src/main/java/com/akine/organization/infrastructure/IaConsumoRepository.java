package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** {@code ia_consumo_diario} e {@code ia_costo_oficial_diario} por JDBC. */
@Repository
class IaConsumoRepository implements IaConsumoRepositoryPort {

	private final JdbcTemplate jdbc;

	IaConsumoRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void sumar(long organizationId, LocalDate dia, String funcion, String modelo, int consultas, long tokensEntrada,
			long tokensSalida, long tokensCacheLeida, long tokensCacheEscrita, BigDecimal costoEstimadoUsd,
			Instant ahora) {
		// Una sola sentencia: dos consultas simultaneas se suman las dos, ninguna pisa a la otra.
		jdbc.update("""
				INSERT INTO ia_consumo_diario (organization_id, dia, funcion, modelo, consultas, tokens_entrada,
				    tokens_salida, tokens_cache_leida, tokens_cache_escrita, costo_estimado_usd, actualizado_en)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (organization_id, dia, funcion, modelo) DO UPDATE SET
				    consultas = ia_consumo_diario.consultas + EXCLUDED.consultas,
				    tokens_entrada = ia_consumo_diario.tokens_entrada + EXCLUDED.tokens_entrada,
				    tokens_salida = ia_consumo_diario.tokens_salida + EXCLUDED.tokens_salida,
				    tokens_cache_leida = ia_consumo_diario.tokens_cache_leida + EXCLUDED.tokens_cache_leida,
				    tokens_cache_escrita = ia_consumo_diario.tokens_cache_escrita + EXCLUDED.tokens_cache_escrita,
				    costo_estimado_usd = CASE WHEN ia_consumo_diario.costo_estimado_usd IS NULL
				        AND EXCLUDED.costo_estimado_usd IS NULL THEN NULL
				        ELSE COALESCE(ia_consumo_diario.costo_estimado_usd, 0) + COALESCE(EXCLUDED.costo_estimado_usd, 0) END,
				    actualizado_en = EXCLUDED.actualizado_en""",
				organizationId, dia, funcion, modelo, consultas, tokensEntrada, tokensSalida, tokensCacheLeida,
				tokensCacheEscrita, costoEstimadoUsd, Timestamp.from(ahora));
	}

	@Override
	public Map<Long, Total> totales(Collection<Long> organizationIds, LocalDate desde, LocalDate hasta) {
		Map<Long, Total> totales = new HashMap<>();
		if (organizationIds.isEmpty()) {
			return totales;
		}
		jdbc.query("""
				SELECT organization_id, SUM(consultas), COALESCE(SUM(costo_estimado_usd), 0),
				       COALESCE(bool_or(costo_estimado_usd IS NULL), false)
				  FROM ia_consumo_diario
				 WHERE organization_id = ANY (?) AND dia >= ? AND dia < ?
				 GROUP BY organization_id""",
				rs -> {
					totales.put(rs.getLong(1), new Total(rs.getLong(2), rs.getBigDecimal(3), rs.getBoolean(4)));
				},
				(Object) organizationIds.toArray(Long[]::new), desde, hasta);
		return totales;
	}

	@Override
	public List<FilaMensual> historial(long organizationId) {
		return jdbc.query("""
				SELECT to_char(dia, 'YYYY-MM'), modelo, SUM(consultas), COALESCE(SUM(costo_estimado_usd), 0)
				  FROM ia_consumo_diario WHERE organization_id = ?
				 GROUP BY 1, modelo ORDER BY 1 DESC, modelo""",
				(rs, n) -> new FilaMensual(YearMonth.parse(rs.getString(1)), rs.getString(2), rs.getLong(3),
						rs.getBigDecimal(4)),
				organizationId);
	}

	@Override
	public Map<Long, BigDecimal> oficialDelPeriodo(Collection<Long> organizationIds, LocalDate desde, LocalDate hasta) {
		Map<Long, BigDecimal> oficial = new HashMap<>();
		if (organizationIds.isEmpty()) {
			return oficial;
		}
		jdbc.query("""
				SELECT organization_id, SUM(costo_usd) FROM ia_costo_oficial_diario
				 WHERE organization_id = ANY (?) AND dia >= ? AND dia < ? GROUP BY organization_id""",
				rs -> {
					oficial.put(rs.getLong(1), rs.getBigDecimal(2));
				},
				(Object) organizationIds.toArray(Long[]::new), desde, hasta);
		return oficial;
	}

	@Override
	public Map<YearMonth, BigDecimal> oficialPorMes(long organizationId) {
		Map<YearMonth, BigDecimal> oficial = new TreeMap<>();
		jdbc.query("""
				SELECT to_char(dia, 'YYYY-MM'), SUM(costo_usd) FROM ia_costo_oficial_diario
				 WHERE organization_id = ? GROUP BY 1""",
				rs -> {
					oficial.put(YearMonth.parse(rs.getString(1)), rs.getBigDecimal(2));
				},
				organizationId);
		return oficial;
	}

	@Override
	public void guardarOficial(long organizationId, LocalDate dia, BigDecimal costoUsd, Instant ahora) {
		jdbc.update("""
				INSERT INTO ia_costo_oficial_diario (organization_id, dia, costo_usd, sincronizado_en)
				VALUES (?, ?, ?, ?)
				ON CONFLICT (organization_id, dia) DO UPDATE SET costo_usd = EXCLUDED.costo_usd,
				    sincronizado_en = EXCLUDED.sincronizado_en""",
				organizationId, dia, costoUsd, Timestamp.from(ahora));
	}
}
