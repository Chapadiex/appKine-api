package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.ReportePlataformaPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/** Adaptador por SQL plano de {@link ReportePlataformaPort}. Solo centros vigentes (no dados de baja). */
@Repository
class ReportePlataformaRepository implements ReportePlataformaPort {

	private final JdbcTemplate jdbc;

	ReportePlataformaRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Centro> centros() {
		return jdbc.query("""
				SELECT o.id, o.created_at, s.status, p.code, s.prueba_hasta, s.pagado_hasta
				  FROM organization o
				  JOIN subscription s ON s.organization_id = o.id
				  JOIN plan p ON p.id = s.plan_id
				 WHERE o.active
				""", (rs, i) -> new Centro(rs.getLong(1), instante(rs, 2), rs.getString(3), rs.getString(4),
				instante(rs, 5), instante(rs, 6)));
	}

	@Override
	public List<Cobro> cobros() {
		return jdbc.query("""
				SELECT organization_id, registrado_en, origen, total, total_usd, periodo_desde, periodo_hasta
				  FROM subscription_cobro
				 WHERE anulado_en IS NULL
				""", (rs, i) -> new Cobro(rs.getLong(1), instante(rs, 2), rs.getString(3), rs.getBigDecimal(4),
				rs.getBigDecimal(5), instante(rs, 6), instante(rs, 7)));
	}

	@Override
	public List<Transicion> transiciones() {
		return jdbc.query("SELECT organization_id, from_status, to_status, occurred_at FROM subscription_transition",
				(rs, i) -> new Transicion(rs.getLong(1), rs.getString(2), rs.getString(3), instante(rs, 4)));
	}

	@Override
	public List<PedidoDePrueba> pedidosDePrueba() {
		return jdbc.query("SELECT estado, created_at FROM solicitud_de_prueba",
				(rs, i) -> new PedidoDePrueba(rs.getString(1), instante(rs, 2)));
	}

	@Override
	public List<CambioDePlan> cambiosDePlan() {
		return jdbc.query("""
				SELECT organization_id, plan_code_anterior, plan_code, estado, created_at
				  FROM pedido_de_cambio_de_plan
				""", (rs, i) -> new CambioDePlan(rs.getLong(1), rs.getString(2), rs.getString(3),
				rs.getString(4), instante(rs, 5)));
	}

	@Override
	public List<Cargo> cargos() {
		return jdbc.query("SELECT organization_id, estado, importe, creado_en FROM cargo_de_suscripcion",
				(rs, i) -> new Cargo(rs.getLong(1), rs.getString(2), rs.getBigDecimal(3), instante(rs, 4)));
	}

	private static Instant instante(ResultSet rs, int columna) throws SQLException {
		Timestamp ts = rs.getTimestamp(columna);
		return ts == null ? null : ts.toInstant();
	}
}
