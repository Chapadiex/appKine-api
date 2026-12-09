package com.akine.organization.infrastructure;

import com.akine.organization.domain.SituacionDeCobro;
import com.akine.organization.domain.port.ContratacionRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.NivelIa;
import com.akine.organization.spi.Servicio;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.akine.organization.spi.PruebasGratis;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Adaptador de {@link ContratacionRepositoryPort} por SQL plano: las filas no tienen
 * comportamiento ni version, son el conjunto de lo contratado.
 *
 * <p><b>Sin marca, todo.</b> Mientras {@code subscription.contratacion_definida} sea false —o la
 * organizacion no tenga suscripcion, como las que arman los ITs por SQL— el centro tiene los dos
 * servicios y la IA, como antes del 18/11/2026. {@link #reemplazar} prende la marca.
 *
 * <p>Reemplazar las filas no borra historia clinica ni economica: el cambio queda en la
 * auditoria y en {@code subscription_transition}.
 */
@Repository
class ContratacionRepository implements ContratacionRepositoryPort {

	private final JdbcTemplate jdbc;

	ContratacionRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<Servicio> serviciosDe(long organizationId) {
		if (!definida(organizationId)) {
			return EnumSet.allOf(Servicio.class);
		}
		Set<Servicio> servicios = EnumSet.noneOf(Servicio.class);
		jdbc.query("SELECT servicio FROM subscription_servicio WHERE organization_id = ?",
				rs -> {
					servicios.add(Servicio.valueOf(rs.getString(1)));
				}, organizationId);
		return servicios;
	}

	@Override
	public Set<Servicio> serviciosEnLecturaDe(long organizationId) {
		Set<Servicio> servicios = EnumSet.noneOf(Servicio.class);
		jdbc.query("SELECT servicio FROM servicio_en_lectura WHERE organization_id = ?",
				rs -> {
					servicios.add(Servicio.valueOf(rs.getString(1)));
				}, organizationId);
		return servicios;
	}

	@Override
	public Set<Adicional> adicionalesDe(long organizationId) {
		if (!definida(organizationId)) {
			return EnumSet.of(Adicional.IA);
		}
		Set<Adicional> adicionales = EnumSet.noneOf(Adicional.class);
		jdbc.query("SELECT adicional FROM subscription_adicional WHERE organization_id = ?",
				rs -> {
					adicionales.add(Adicional.valueOf(rs.getString(1)));
				}, organizationId);
		return adicionales;
	}

	@Override
	public boolean nacioEnPrueba(long organizationId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM subscription_transition WHERE organization_id = ?"
						+ " AND from_status IS NULL AND to_status = 'PRUEBA')",
				Boolean.class, organizationId));
	}

	@Override
	public void reemplazar(long organizationId, Set<Servicio> servicios, Set<Adicional> adicionales) {
		// Lo que se deja queda en solo lectura; lo que se vuelve a sumar deja de estarlo (26/11/2026).
		for (Servicio antes : serviciosDe(organizationId)) {
			if (!servicios.contains(antes)) {
				jdbc.update("INSERT INTO servicio_en_lectura (organization_id, servicio, desde) VALUES (?, ?, now())"
						+ " ON CONFLICT (organization_id, servicio) DO NOTHING", organizationId, antes.name());
			}
		}
		for (Servicio servicio : servicios) {
			jdbc.update("DELETE FROM servicio_en_lectura WHERE organization_id = ? AND servicio = ?",
					organizationId, servicio.name());
		}
		jdbc.update("DELETE FROM subscription_servicio WHERE organization_id = ?", organizationId);
		for (Servicio servicio : servicios) {
			jdbc.update("INSERT INTO subscription_servicio (organization_id, servicio, created_at) "
					+ "VALUES (?, ?, now())", organizationId, servicio.name());
		}
		jdbc.update("DELETE FROM subscription_adicional WHERE organization_id = ?", organizationId);
		for (Adicional adicional : adicionales) {
			jdbc.update("INSERT INTO subscription_adicional (organization_id, adicional, created_at) "
					+ "VALUES (?, ?, now())", organizationId, adicional.name());
		}
		jdbc.update("UPDATE subscription SET contratacion_definida = true WHERE organization_id = ?",
				organizationId);
	}

	@Override
	public List<PruebasGratis.PruebaEnCurso> pruebasQueTerminanEntre(Instant desde, Instant hasta) {
		return jdbc.query("""
				SELECT o.id, o.name, s.prueba_hasta
				  FROM subscription s
				  JOIN organization o ON o.id = s.organization_id AND o.active
				 WHERE s.status = 'PRUEBA' AND s.active
				   AND s.prueba_hasta >= ? AND s.prueba_hasta < ?
				 ORDER BY s.prueba_hasta, o.id""",
				(rs, n) -> new PruebasGratis.PruebaEnCurso(rs.getLong(1), rs.getString(2),
						rs.getTimestamp(3).toInstant()),
				Timestamp.from(desde), Timestamp.from(hasta));
	}

	@Override
	public List<PruebasGratis.PagoQueVence> pagosQueVencenEntre(Instant desde, Instant hasta) {
		return jdbc.query("""
				SELECT o.id, o.name, s.pagado_hasta,
				       EXISTS (SELECT 1 FROM debito_automatico d
				                WHERE d.organization_id = o.id AND d.estado = 'AUTORIZADO') AS debito_autorizado
				  FROM subscription s
				  JOIN organization o ON o.id = s.organization_id AND o.active
				 WHERE s.status = 'ACTIVA' AND s.active
				   AND s.pagado_hasta >= ? AND s.pagado_hasta < ?
				 ORDER BY s.pagado_hasta, o.id""",
				(rs, n) -> {
					Instant pagadoHasta = rs.getTimestamp(3).toInstant();
					return new PruebasGratis.PagoQueVence(rs.getLong(1), rs.getString(2), pagadoHasta,
							SituacionDeCobro.soloLecturaDesde(pagadoHasta), SituacionDeCobro.cierreEl(pagadoHasta),
							rs.getBoolean(4));
				},
				Timestamp.from(desde), Timestamp.from(hasta));
	}

	@Override
	public Set<Long> administradores(long organizationId) {
		return new HashSet<>(jdbc.queryForList("""
				SELECT DISTINCT account_id FROM membership
				 WHERE organization_id = ? AND role_code = 'ORG_ADMIN' AND estado = 'ACTIVA'
				   AND active AND deleted_at IS NULL AND valid_from <= now()
				   AND (valid_until IS NULL OR valid_until > now())""", Long.class, organizationId));
	}

	@Override
	public boolean definida(long organizationId) {
		List<Boolean> marca = jdbc.queryForList(
				"SELECT contratacion_definida FROM subscription WHERE organization_id = ?",
				Boolean.class, organizationId);
		return !marca.isEmpty() && Boolean.TRUE.equals(marca.get(0));
	}

	@Override
	public Set<Long> conAdicional(java.util.Collection<Long> organizationIds, Adicional adicional) {
		// IA cuenta en cualquiera de sus dos niveles; IA_PROPIA, solo la propia (06/12/2026). Un centro
		// sin contratacion definida tiene la IA integrada, nunca la propia.
		if (organizationIds.isEmpty()) {
			return Set.of();
		}
		Set<Long> con = new HashSet<>();
		String sinDefinir = adicional == Adicional.IA_PROPIA ? "" : "s.contratacion_definida = false OR ";
		jdbc.query("SELECT s.organization_id FROM subscription s"
						+ " WHERE s.organization_id = ANY (?) AND s.deleted_at IS NULL"
						+ " AND (" + sinDefinir + "EXISTS (SELECT 1 FROM subscription_adicional a"
						+ " WHERE a.organization_id = s.organization_id AND a.adicional = ANY (?)))",
				rs -> {
					con.add(rs.getLong(1));
				},
				organizationIds.toArray(Long[]::new), niveles(adicional));
		return con;
	}

	@Override
	public Set<Long> centrosCon(Servicio servicio, Adicional adicional, Boolean conAdicional, NivelIa nivelIa) {
		StringBuilder sql = new StringBuilder(
				"SELECT s.organization_id FROM subscription s WHERE s.deleted_at IS NULL");
		List<Object> parametros = new java.util.ArrayList<>();
		if (servicio != null) {
			sql.append(" AND (s.contratacion_definida = false OR EXISTS (SELECT 1 FROM subscription_servicio ss")
					.append(" WHERE ss.organization_id = s.organization_id AND ss.servicio = ?))");
			parametros.add(servicio.name());
		}
		if (adicional != null && conAdicional != null) {
			String existe = "EXISTS (SELECT 1 FROM subscription_adicional a"
					+ " WHERE a.organization_id = s.organization_id AND a.adicional = ANY (?))";
			sql.append(conAdicional
					? " AND (s.contratacion_definida = false OR " + existe + ")"
					: " AND s.contratacion_definida = true AND NOT " + existe);
			parametros.add(niveles(adicional));
		}
		if (nivelIa != null) {
			// Sin contratacion definida, el centro tiene la IA integrada.
			String tiene = "EXISTS (SELECT 1 FROM subscription_adicional m"
					+ " WHERE m.organization_id = s.organization_id AND m.adicional = ANY (?))";
			sql.append(switch (nivelIa) {
				case INTEGRADA -> " AND (s.contratacion_definida = false OR " + tiene + ")";
				case PROPIA -> " AND s.contratacion_definida = true AND " + tiene;
				case NINGUNA -> " AND s.contratacion_definida = true AND NOT " + tiene;
			});
			parametros.add(switch (nivelIa) {
				case INTEGRADA -> new String[] {Adicional.IA.name()};
				case PROPIA -> new String[] {Adicional.IA_PROPIA.name()};
				case NINGUNA -> niveles(Adicional.IA);
			});
		}
		return new HashSet<>(jdbc.queryForList(sql.toString(), Long.class, parametros.toArray()));
	}

	@Override
	public java.util.Map<Long, Set<Servicio>> serviciosDeVarios(java.util.Collection<Long> organizationIds) {
		java.util.Map<Long, Set<Servicio>> porCentro = new java.util.HashMap<>();
		if (organizationIds.isEmpty()) {
			return porCentro;
		}
		jdbc.query("SELECT s.organization_id, s.contratacion_definida, ss.servicio FROM subscription s"
						+ " LEFT JOIN subscription_servicio ss ON ss.organization_id = s.organization_id"
						+ " WHERE s.organization_id = ANY (?) AND s.deleted_at IS NULL",
				rs -> {
					Set<Servicio> servicios = porCentro.computeIfAbsent(rs.getLong(1),
							id -> EnumSet.noneOf(Servicio.class));
					if (!rs.getBoolean(2)) {
						servicios.addAll(EnumSet.allOf(Servicio.class));
					} else if (rs.getString(3) != null) {
						servicios.add(Servicio.valueOf(rs.getString(3)));
					}
				},
				// El cast evita que el arreglo se reparta como varargs: es UN parametro, el de ANY (?).
				(Object) organizationIds.toArray(Long[]::new));
		return porCentro;
	}

	/** IA busca los dos niveles de IA; IA_PROPIA, solo el suyo. */
	private static String[] niveles(Adicional adicional) {
		return adicional == Adicional.IA
				? new String[] {Adicional.IA.name(), Adicional.IA_PROPIA.name()}
				: new String[] {adicional.name()};
	}
}
