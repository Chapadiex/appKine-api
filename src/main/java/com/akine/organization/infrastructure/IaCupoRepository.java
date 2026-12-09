package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.IaCupoRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** {@code ia_cupo_del_centro} por JDBC: solo se agregan filas. */
@Repository
class IaCupoRepository implements IaCupoRepositoryPort {

	private final JdbcTemplate jdbc;

	IaCupoRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Tramo> vigenteEn(long organizationId, Instant en) {
		return jdbc.query("""
				SELECT cupo_usd, vigente_desde FROM ia_cupo_del_centro
				 WHERE organization_id = ? AND vigente_desde <= ?
				 ORDER BY vigente_desde DESC, id DESC LIMIT 1""",
				(rs, n) -> new Tramo(rs.getBigDecimal(1), rs.getTimestamp(2).toInstant()),
				organizationId, Timestamp.from(en)).stream().findFirst();
	}

	@Override
	public List<Tramo> historia(long organizationId) {
		return jdbc.query("""
				SELECT cupo_usd, vigente_desde FROM ia_cupo_del_centro WHERE organization_id = ?
				 ORDER BY vigente_desde DESC, id DESC""",
				(rs, n) -> new Tramo(rs.getBigDecimal(1), rs.getTimestamp(2).toInstant()), organizationId);
	}

	@Override
	public void fijar(long organizationId, BigDecimal cupoUsd, Instant vigenteDesde, Long fijadoPor, Instant ahora) {
		jdbc.update("""
				INSERT INTO ia_cupo_del_centro (organization_id, cupo_usd, vigente_desde, fijado_por, fijado_en)
				VALUES (?, ?, ?, ?, ?)""",
				organizationId, cupoUsd, Timestamp.from(vigenteDesde), fijadoPor, Timestamp.from(ahora));
	}
}
