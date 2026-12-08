package com.akine.organization.infrastructure.arca;

import com.akine.organization.domain.port.ArcaSimuladaNumeroPort;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code arca_simulada_numero} por JDBC: dos sentencias, sin entidad. */
@Repository
class ArcaSimuladaNumeroJdbc implements ArcaSimuladaNumeroPort {

	private final JdbcTemplate jdbc;

	ArcaSimuladaNumeroJdbc(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public long ultimo(String cuit, int puntoVenta, int tipoComprobante) {
		Long ultimo = jdbc.query("""
				SELECT ultimo FROM arca_simulada_numero
				WHERE cuit = ? AND punto_venta = ? AND tipo_comprobante = ?""",
				rs -> rs.next() ? rs.getLong(1) : null, cuit, puntoVenta, tipoComprobante);
		return ultimo == null ? 0L : ultimo;
	}

	@Override
	public void registrar(String cuit, int puntoVenta, int tipoComprobante, long numero) {
		jdbc.update("""
				INSERT INTO arca_simulada_numero (cuit, punto_venta, tipo_comprobante, ultimo)
				VALUES (?, ?, ?, ?)
				ON CONFLICT (cuit, punto_venta, tipo_comprobante)
				DO UPDATE SET ultimo = GREATEST(arca_simulada_numero.ultimo, EXCLUDED.ultimo)""",
				cuit, puntoVenta, tipoComprobante, numero);
	}
}
