package com.akine.activity.infrastructure;

import com.akine.activity.spi.ActividadDePersona;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Lecturas por persona para el portal. SQL directo y no las entidades: son tres listados chicos de
 * solo lectura que cruzan clase e inscripcion, y no hay ninguna regla de dominio que reusar.
 */
@Component
class JdbcActividadDePersona implements ActividadDePersona {

	private final NamedParameterJdbcTemplate jdbc;

	JdbcActividadDePersona(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	@Transactional(readOnly = true)
	public List<InscripcionDePersona> inscripcionesVigentes(long organizationId, long personaId, Instant ahora) {
		return jdbc.query("""
				SELECT c.id, c.titulo, c.consultorio_id, c.inicio, c.fin, i.estado, i.posicion_espera
				  FROM inscripcion_clase i JOIN clase_programada c ON c.id = i.clase_id
				 WHERE i.organization_id = :org AND i.persona_id = :persona
				   AND i.deleted_at IS NULL AND i.estado <> 'CANCELADA'
				   AND c.deleted_at IS NULL AND c.estado <> 'CANCELADA' AND c.inicio >= :ahora
				 ORDER BY c.inicio, c.id LIMIT 50""",
				new MapSqlParameterSource("org", organizationId).addValue("persona", personaId)
						.addValue("ahora", Timestamp.from(ahora)),
				(rs, n) -> new InscripcionDePersona(rs.getLong(1), rs.getString(2), rs.getLong(3),
						rs.getTimestamp(4).toInstant(), rs.getTimestamp(5).toInstant(), rs.getString(6),
						(Integer) rs.getObject(7)));
	}

	@Override
	@Transactional(readOnly = true)
	public List<AsistenciaDePersona> asistencias(long organizationId, long personaId, Instant desde, Instant hasta) {
		return jdbc.query("""
				SELECT c.id, c.titulo, c.inicio, a.resultado
				  FROM asistencia_actividad a JOIN clase_programada c ON c.id = a.clase_id
				 WHERE a.organization_id = :org AND a.persona_id = :persona
				   AND c.inicio >= :desde AND c.inicio < :hasta
				 ORDER BY c.inicio DESC, c.id DESC LIMIT 100""",
				new MapSqlParameterSource("org", organizationId).addValue("persona", personaId)
						.addValue("desde", Timestamp.from(desde)).addValue("hasta", Timestamp.from(hasta)),
				(rs, n) -> new AsistenciaDePersona(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
						rs.getString(4)));
	}

	@Override
	@Transactional(readOnly = true)
	public List<PaseDePersona> pases(long organizationId, long personaId, LocalDate hoy) {
		return jdbc.query("""
				SELECT id, snapshot_nombre, tipo, creditos_disponibles, vigencia_desde, vigencia_hasta, estado
				  FROM pase_servicio
				 WHERE organization_id = :org AND persona_id = :persona
				   AND (estado = 'ACTIVO' OR vigencia_hasta >= :hace90)
				 ORDER BY vigencia_hasta DESC, id DESC LIMIT 20""",
				new MapSqlParameterSource("org", organizationId).addValue("persona", personaId)
						.addValue("hace90", hoy.minusDays(90)),
				(rs, n) -> {
					LocalDate desde = rs.getObject(5, LocalDate.class);
					LocalDate hasta = rs.getObject(6, LocalDate.class);
					int saldo = rs.getInt(4);
					String estado = rs.getString(7);
					// La misma regla que PaseView.de: activo, con saldo, y hoy dentro de la vigencia.
					boolean vigente = "ACTIVO".equals(estado) && saldo > 0
							&& (desde == null || !hoy.isBefore(desde)) && (hasta == null || !hoy.isAfter(hasta));
					return new PaseDePersona(rs.getLong(1), rs.getString(2), rs.getString(3), saldo, hasta, estado,
							vigente);
				});
	}
}
