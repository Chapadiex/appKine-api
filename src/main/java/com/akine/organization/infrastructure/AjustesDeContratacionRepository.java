package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.AjustesDeContratacionPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Adaptador por SQL plano de {@link AjustesDeContratacionPort}. Servicios y adicionales viajan como CSV. */
@Repository
class AjustesDeContratacionRepository implements AjustesDeContratacionPort {

	private static final String COLUMNAS_CAMBIO =
			"id, organization_id, plan_code, servicios, adicionales, rige_desde, costo, creado_por";

	private final JdbcTemplate jdbc;

	AjustesDeContratacionRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private final RowMapper<CambioProgramado> cambio = (rs, i) -> new CambioProgramado(
			rs.getLong("id"), rs.getLong("organization_id"), rs.getString("plan_code"),
			enums(rs.getString("servicios"), Servicio.class), enums(rs.getString("adicionales"), Adicional.class),
			rs.getTimestamp("rige_desde").toInstant(), rs.getBigDecimal("costo"), rs.getLong("creado_por"));

	@Override
	public Optional<CambioProgramado> pendienteDe(long organizationId) {
		return jdbc.query("SELECT " + COLUMNAS_CAMBIO + " FROM contratacion_programada"
				+ " WHERE organization_id = ? AND estado = 'PENDIENTE'", cambio, organizationId).stream().findFirst();
	}

	@Override
	public void programar(long organizationId, String planCode, Set<Servicio> servicios,
			Set<Adicional> adicionales, Instant rigeDesde, BigDecimal costo, long creadoPor, Instant ahora) {
		cancelarPendiente(organizationId, ahora);
		jdbc.update("INSERT INTO contratacion_programada (organization_id, plan_code, servicios, adicionales,"
						+ " rige_desde, costo, creado_por, creado_en) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
				organizationId, planCode, csv(servicios), csv(adicionales), Timestamp.from(rigeDesde), costo,
				creadoPor, Timestamp.from(ahora));
	}

	@Override
	public boolean cancelarPendiente(long organizationId, Instant ahora) {
		return jdbc.update("UPDATE contratacion_programada SET estado = 'CANCELADO', resuelto_en = ?"
				+ " WHERE organization_id = ? AND estado = 'PENDIENTE'", Timestamp.from(ahora), organizationId) > 0;
	}

	@Override
	public List<CambioProgramado> pendientesHasta(Instant ahora) {
		return jdbc.query("SELECT " + COLUMNAS_CAMBIO + " FROM contratacion_programada"
				+ " WHERE estado = 'PENDIENTE' AND rige_desde <= ? ORDER BY rige_desde, id", cambio,
				Timestamp.from(ahora));
	}

	@Override
	public void marcarAplicado(long id, Instant ahora) {
		jdbc.update("UPDATE contratacion_programada SET estado = 'APLICADO', resuelto_en = ? WHERE id = ?",
				Timestamp.from(ahora), id);
	}

	@Override
	public void registrarCargo(long organizationId, String concepto, BigDecimal importe, long creadoPor,
			Instant ahora) {
		jdbc.update("INSERT INTO cargo_de_suscripcion (organization_id, concepto, importe, creado_por, creado_en)"
				+ " VALUES (?, ?, ?, ?, ?)", organizationId, concepto, importe, creadoPor, Timestamp.from(ahora));
	}

	@Override
	public List<Cargo> cargosDe(long organizationId) {
		return jdbc.query("SELECT id, organization_id, concepto, importe, moneda, estado, creado_en, resuelto_en,"
						+ " nota FROM cargo_de_suscripcion WHERE organization_id = ? ORDER BY creado_en DESC, id DESC",
				(rs, i) -> new Cargo(rs.getLong("id"), rs.getLong("organization_id"), rs.getString("concepto"),
						rs.getBigDecimal("importe"), rs.getString("moneda").trim(), rs.getString("estado"),
						rs.getTimestamp("creado_en").toInstant(),
						rs.getTimestamp("resuelto_en") == null ? null : rs.getTimestamp("resuelto_en").toInstant(),
						rs.getString("nota")),
				organizationId);
	}

	@Override
	public boolean resolverCargo(long organizationId, long cargoId, String estado, String nota, Instant ahora) {
		return jdbc.update("UPDATE cargo_de_suscripcion SET estado = ?, nota = COALESCE(?, nota), resuelto_en = ?"
						+ " WHERE id = ? AND organization_id = ? AND estado = 'PENDIENTE'",
				estado, nota, Timestamp.from(ahora), cargoId, organizationId) > 0;
	}

	private static String csv(Set<? extends Enum<?>> valores) {
		return valores.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
	}

	private static <E extends Enum<E>> Set<E> enums(String csv, Class<E> tipo) {
		Set<E> valores = EnumSet.noneOf(tipo);
		if (csv != null && !csv.isBlank()) {
			Arrays.stream(csv.split(",")).map(String::trim).forEach(v -> valores.add(Enum.valueOf(tipo, v)));
		}
		return valores;
	}
}
