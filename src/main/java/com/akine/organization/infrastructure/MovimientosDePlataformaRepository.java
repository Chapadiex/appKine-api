package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.MovimientosDePlataformaPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Adaptador por SQL plano de {@link MovimientosDePlataformaPort}: une cobros y cargos en una sola
 * vista y filtra sobre ella. Los centros dados de baja tambien aparecen: lo cobrado no se olvida.
 */
@Repository
class MovimientosDePlataformaRepository implements MovimientosDePlataformaPort {

	private static final String UNION = """
			SELECT 'COBRO' AS tipo, c.id, c.organization_id, o.name AS centro, c.registrado_en AS fecha,
			       c.origen, c.meses, c.periodo_desde, c.periodo_hasta, c.total AS importe_ars,
			       c.total_usd AS importe_usd, c.descuento_porcentaje,
			       CASE WHEN c.anulado_en IS NULL THEN 'VIGENTE' ELSE 'ANULADO' END AS estado,
			       c.motivo_anulacion AS detalle, c.nota
			  FROM subscription_cobro c JOIN organization o ON o.id = c.organization_id
			UNION ALL
			SELECT 'CARGO', g.id, g.organization_id, o.name, g.creado_en, 'MANUAL', NULL, NULL, NULL, NULL,
			       g.importe, NULL, g.estado, g.concepto, g.nota
			  FROM cargo_de_suscripcion g JOIN organization o ON o.id = g.organization_id
			""";

	private final JdbcTemplate jdbc;

	MovimientosDePlataformaRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Movimiento> buscar(Filtro filtro, int pagina, int tamano) {
		List<Object> parametros = new ArrayList<>();
		String where = where(filtro, parametros);
		parametros.add(tamano);
		parametros.add((long) pagina * tamano);
		return jdbc.query("SELECT * FROM (" + UNION + ") m" + where
						+ " ORDER BY m.fecha DESC, m.tipo, m.id DESC LIMIT ? OFFSET ?",
				(rs, i) -> new Movimiento(rs.getString("tipo"), rs.getLong("id"), rs.getLong("organization_id"),
						rs.getString("centro"), instante(rs.getTimestamp("fecha")), rs.getString("origen"),
						(Integer) rs.getObject("meses"), instante(rs.getTimestamp("periodo_desde")),
						instante(rs.getTimestamp("periodo_hasta")), rs.getBigDecimal("importe_ars"),
						rs.getBigDecimal("importe_usd"), rs.getBigDecimal("descuento_porcentaje"),
						rs.getString("estado"), rs.getString("detalle"), rs.getString("nota")),
				parametros.toArray());
	}

	@Override
	public long contar(Filtro filtro) {
		List<Object> parametros = new ArrayList<>();
		String where = where(filtro, parametros);
		Long total = jdbc.queryForObject("SELECT COUNT(*) FROM (" + UNION + ") m" + where, Long.class,
				parametros.toArray());
		return total == null ? 0 : total;
	}

	@Override
	public Totales totales(Filtro filtro) {
		List<Object> parametros = new ArrayList<>();
		String where = where(filtro, parametros);
		return jdbc.queryForObject("""
						SELECT COALESCE(SUM(CASE WHEN (m.tipo = 'COBRO' AND m.estado = 'VIGENTE')
						                           OR (m.tipo = 'CARGO' AND m.estado = 'PAGADO')
						                         THEN m.importe_usd END), 0) AS cobrado_usd,
						       COALESCE(SUM(CASE WHEN m.tipo = 'COBRO' AND m.estado = 'VIGENTE'
						                         THEN m.importe_ars END), 0) AS cobrado_ars,
						       COALESCE(SUM(CASE WHEN m.tipo = 'CARGO' AND m.estado = 'PENDIENTE'
						                         THEN m.importe_usd END), 0) AS pendiente_usd
						  FROM (""" + UNION + ") m" + where,
				(rs, i) -> new Totales(rs.getBigDecimal("cobrado_usd"), rs.getBigDecimal("cobrado_ars"),
						rs.getBigDecimal("pendiente_usd")),
				parametros.toArray());
	}

	private static String where(Filtro filtro, List<Object> parametros) {
		StringBuilder sql = new StringBuilder(" WHERE 1 = 1");
		if (filtro.q() != null && !filtro.q().isBlank()) {
			sql.append(" AND (m.centro LIKE ? OR m.detalle LIKE ? OR m.nota LIKE ?"
					+ " OR m.origen = ANY (string_to_array(?, ',')))");
			String patron = "%" + filtro.q().strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
			parametros.add(patron);
			parametros.add(patron);
			parametros.add(patron);
			parametros.add(origenesPorEtiqueta(filtro.q()));
		}
		if (filtro.tipo() != null) {
			sql.append(" AND m.tipo = ?");
			parametros.add(filtro.tipo());
		}
		if (filtro.origen() != null) {
			sql.append(" AND m.origen = ?");
			parametros.add(filtro.origen());
		}
		if (filtro.estado() != null) {
			sql.append(" AND m.estado = ?");
			parametros.add(filtro.estado());
		}
		if (filtro.desde() != null) {
			sql.append(" AND (m.fecha AT TIME ZONE 'America/Argentina/Cordoba')::date >= ?");
			parametros.add(filtro.desde());
		}
		if (filtro.hasta() != null) {
			sql.append(" AND (m.fecha AT TIME ZONE 'America/Argentina/Cordoba')::date <= ?");
			parametros.add(filtro.hasta());
		}
		return sql.toString();
	}

	/** El origen se ve como "Mercado Pago" o "Débito automático": codigos cuya etiqueta contiene el texto. */
	private static String origenesPorEtiqueta(String q) {
		java.util.Map<String, String> etiquetas = java.util.Map.of(
				"MANUAL", "Manual", "MERCADO_PAGO", "Mercado Pago",
				"DEBITO_AUTOMATICO", "Débito automático");
		String codigos = etiquetas.entrySet().stream()
				.filter(e -> com.akine.platform.spi.listado.TextoDeBusqueda.contiene(e.getValue(), q))
				.map(java.util.Map.Entry::getKey).sorted()
				.collect(java.util.stream.Collectors.joining(","));
		return codigos.isEmpty() ? "-" : codigos;
	}

	private static Instant instante(Timestamp ts) {
		return ts == null ? null : ts.toInstant();
	}
}
