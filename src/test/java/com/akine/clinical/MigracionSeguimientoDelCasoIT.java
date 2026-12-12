package com.akine.clinical;

import com.akine.TestcontainersConfiguration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V93 a V96 sobre una base que ya tiene casos y sesiones con {@code dolor_zona} en texto libre,
 * como la de demo: el backfill de la zona y el lado del caso, los grupos de las medidas globales,
 * la LEFS y las tablas nuevas de metas y actividades.
 *
 * <p>Se migra hasta la V90 (la ultima antes de estas), se siembra y se aplica el resto. Las filas de caso y sesion se cargan
 * con {@code session_replication_role = replica} para no armar el grafo entero de pacientes,
 * ofertas y profesionales: lo que se prueba es el SQL de las migraciones, no las FK viejas.
 */
class MigracionSeguimientoDelCasoIT {

	private static final AtomicInteger BASES = new AtomicInteger();
	private static final Instant BASE = Instant.parse("2026-10-01T12:00:00Z");

	@Test
	void backfillDeZonaYLadoConDatosReales() {
		JdbcTemplate jdbc = jdbc(baseNueva());
		flyway(jdbc, "90").migrate();
		Map<String, Long> casos = sembrar(jdbc);

		flyway(jdbc, null).migrate();

		assertThat(ubicacion(jdbc, casos.get("rodilla"))).isEqualTo("RODILLA/DERECHA");
		assertThat(ubicacion(jdbc, casos.get("hombros"))).isEqualTo("HOMBRO/BILATERAL");
		assertThat(ubicacion(jdbc, casos.get("cervical"))).isEqualTo("CERVICAL/NO_APLICA");
		assertThat(ubicacion(jdbc, casos.get("hemicuerpo"))).isEqualTo("HEMICUERPO/NO_APLICA");
		assertThat(ubicacion(jdbc, casos.get("muneca"))).isEqualTo("MUNECA_MANO/IZQUIERDA");
		assertThat(ubicacion(jdbc, casos.get("ladoDeLaSesion"))).isEqualTo("RODILLA/IZQUIERDA");
		assertThat(ubicacion(jdbc, casos.get("desempate"))).as("empate: gana la mas reciente")
				.isEqualTo("CODO/DERECHA");
		assertThat(ubicacion(jdbc, casos.get("desconocida"))).isEqualTo("null/null");
		assertThat(ubicacion(jdbc, casos.get("sinSesiones"))).isEqualTo("null/null");
		assertThat(ubicacion(jdbc, casos.get("borrada"))).as("la sesion borrada no cuenta")
				.isEqualTo("null/null");

		// El motor rechaza lo que el dominio tambien rechaza.
		assertThatThrownBy(() -> jdbc.update("UPDATE caso_clinico SET zona = NULL, lateralidad = 'DERECHA' "
				+ "WHERE id = ?", casos.get("rodilla"))).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("UPDATE caso_clinico SET zona = 'NARIZ' WHERE id = ?",
				casos.get("rodilla"))).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void medidasGlobalesConGrupoYLaLefs() {
		JdbcTemplate jdbc = jdbc(baseNueva());
		flyway(jdbc, null).migrate();

		Map<String, Object> lefs = jdbc.queryForMap("""
				SELECT tipo, unidad, minimo, maximo, mejora_cuando, grupo, cambio_importante, name
				  FROM medicion_definicion WHERE organization_id IS NULL AND codigo = 'LEFS'
				""");
		assertThat(lefs).containsEntry("tipo", "ESCALA").containsEntry("grupo", "FUNCION")
				.containsEntry("mejora_cuando", "SUBE")
				.containsEntry("name", "LEFS (cuestionario de miembro inferior)");
		assertThat((BigDecimal) lefs.get("minimo")).isEqualByComparingTo("0");
		assertThat((BigDecimal) lefs.get("maximo")).isEqualByComparingTo("80");
		assertThat((BigDecimal) lefs.get("cambio_importante")).isEqualByComparingTo("9");

		assertThat(jdbc.queryForObject("SELECT count(*) FROM medicion_definicion WHERE organization_id IS NULL",
				Long.class)).isEqualTo(28L);
		assertThat(jdbc.queryForList("SELECT DISTINCT grupo FROM medicion_definicion "
				+ "WHERE organization_id IS NULL AND codigo LIKE 'GONIO\\_%'", String.class))
				.containsExactly("MOVILIDAD");
		assertThat(grupo(jdbc, "TIMED_UP_AND_GO")).isEqualTo("FUNCION");
		assertThat(grupo(jdbc, "APOYO_MONOPODAL")).isEqualTo("EQUILIBRIO");
		assertThat(grupo(jdbc, "PERIMETRO_TOBILLO")).isEqualTo("EDEMA");
		assertThat(grupo(jdbc, "DINAMOMETRIA_MANO")).isEqualTo("FUERZA");
		assertThat(grupo(jdbc, "TEST_NEER")).isEqualTo("OTRO");

		// La referencia es positiva y solo para medidas numericas.
		assertThatThrownBy(() -> jdbc.update("UPDATE medicion_definicion SET cambio_importante = 1 "
				+ "WHERE organization_id IS NULL AND codigo = 'TEST_NEER'"))
				.isInstanceOf(DataIntegrityViolationException.class);

		// Las tablas nuevas existen con organization_id obligatorio.
		for (String tabla : new String[] {"caso_meta", "caso_actividad", "sesion_actividad",
				"sesion_version_actividad"}) {
			assertThat(jdbc.queryForObject("""
					SELECT is_nullable FROM information_schema.columns
					 WHERE table_schema = current_schema() AND table_name = ? AND column_name = 'organization_id'
					""", String.class, tabla)).as(tabla).isEqualTo("NO");
		}
	}

	// ---------------------------------------------------------------------------------------------

	private static Map<String, Long> sembrar(JdbcTemplate base) {
		SingleConnectionDataSource una = new SingleConnectionDataSource(
				((DriverManagerDataSource) base.getDataSource()).getUrl(), usuario(), clave(), true);
		try {
			JdbcTemplate jdbc = new JdbcTemplate(una);
			jdbc.execute("SET session_replication_role = replica");
			long org = jdbc.queryForObject("INSERT INTO organization(name,slug,timezone,created_at,updated_at) "
					+ "VALUES ('Centro Migracion','centro-v93','America/Argentina/Buenos_Aires',now(),now()) "
					+ "RETURNING id", Long.class);
			Siembra s = new Siembra(jdbc, org);

			long rodilla = s.caso();
			s.sesion(rodilla, "rodilla derecha", "DERECHA", 1, false);
			s.sesion(rodilla, "rodilla derecha", "DERECHA", 2, false);
			s.sesion(rodilla, "columna lumbar", "NO_APLICA", 3, false);
			long hombros = s.caso();
			s.sesion(hombros, "ambos hombros", "BILATERAL", 1, false);
			long cervical = s.caso();
			s.sesion(cervical, "columna cervical", "NO_APLICA", 1, false);
			long hemicuerpo = s.caso();
			s.sesion(hemicuerpo, "hemicuerpo", "NO_APLICA", 1, false);
			s.sesion(hemicuerpo, null, null, 2, false);
			s.sesion(hemicuerpo, null, null, 3, false);
			long muneca = s.caso();
			s.sesion(muneca, "muñeca izquierda", "IZQUIERDA", 1, false);
			long ladoDeLaSesion = s.caso();
			s.sesion(ladoDeLaSesion, "Rodilla", "IZQUIERDA", 1, false);
			long desempate = s.caso();
			s.sesion(desempate, "hombro izquierdo", "IZQUIERDA", 1, false);
			s.sesion(desempate, "codo derecho", "DERECHA", 5, false);
			long desconocida = s.caso();
			s.sesion(desconocida, "dolor difuso", null, 1, false);
			long sinSesiones = s.caso();
			long borrada = s.caso();
			s.sesion(borrada, "hombro derecho", "DERECHA", 1, true);

			return Map.of("rodilla", rodilla, "hombros", hombros, "cervical", cervical,
					"hemicuerpo", hemicuerpo, "muneca", muneca, "ladoDeLaSesion", ladoDeLaSesion,
					"desempate", desempate, "desconocida", desconocida, "sinSesiones", sinSesiones,
					"borrada", borrada);
		} finally {
			una.destroy();
		}
	}

	/** Filas sinteticas de caso y sesion; las FK a historia, oferta y profesional no se validan. */
	private static final class Siembra {

		private final JdbcTemplate jdbc;
		private final long org;
		private int numeroCaso;

		Siembra(JdbcTemplate jdbc, long org) {
			this.jdbc = jdbc;
			this.org = org;
		}

		long caso() {
			numeroCaso++;
			return jdbc.queryForObject("""
					INSERT INTO caso_clinico (organization_id, historia_clinica_id, numero_caso, oferta_id,
					                          oferta_consultorio_id, diagnostico_presuntivo, estado,
					                          abierto_en, abierto_por, version, created_at, updated_at)
					VALUES (?, 900, ?, 901, 902, 'Diagnostico sintetico', 'ACTIVO', now(), 903, 0, now(), now())
					RETURNING id
					""", Long.class, org, numeroCaso);
		}

		void sesion(long caso, String zona, String lado, int dia, boolean borrada) {
			Timestamp cuando = Timestamp.from(BASE.plus(dia, ChronoUnit.DAYS));
			jdbc.update("""
					INSERT INTO sesion (organization_id, consultorio_id, historia_clinica_id, oferta_id,
					                    profesional_membership_id, estado, iniciada_en, iniciada_por_cuenta_id,
					                    caso_id, dolor_zona, dolor_lateralidad, deleted_at, version,
					                    created_at, updated_at)
					VALUES (?, 902, 900, 901, 904, 'BORRADOR', ?, 903, ?, ?, ?, ?, 0, now(), now())
					""", org, cuando, caso, zona, lado, borrada ? cuando : null);
		}
	}

	private static String ubicacion(JdbcTemplate jdbc, long caso) {
		return jdbc.queryForObject("SELECT coalesce(zona, 'null') || '/' || coalesce(lateralidad, 'null') "
				+ "FROM caso_clinico WHERE id = ?", String.class, caso);
	}

	private static String grupo(JdbcTemplate jdbc, String codigo) {
		return jdbc.queryForObject("SELECT grupo FROM medicion_definicion WHERE organization_id IS NULL "
				+ "AND codigo = ?", String.class, codigo);
	}

	private static Flyway flyway(JdbcTemplate jdbc, String hasta) {
		var config = Flyway.configure().dataSource(jdbc.getDataSource()).locations("classpath:db/migration");
		if (hasta != null) {
			config.target(MigrationVersion.fromVersion(hasta));
		}
		return config.load();
	}

	private static JdbcTemplate jdbc(String url) {
		return new JdbcTemplate(new DriverManagerDataSource(url, usuario(), clave()));
	}

	private static String usuario() {
		return TestcontainersConfiguration.servidor().getUsername();
	}

	private static String clave() {
		return TestcontainersConfiguration.servidor().getPassword();
	}

	/** Una base descartable en el servidor compartido de los tests. */
	private static String baseNueva() {
		PostgreSQLContainer servidor = TestcontainersConfiguration.servidor();
		servidor.start();
		String base = "akine_v93_" + BASES.incrementAndGet();
		try (Connection admin = DriverManager.getConnection(servidor.getJdbcUrl(), servidor.getUsername(),
				servidor.getPassword());
				Statement sql = admin.createStatement()) {
			sql.execute("DROP DATABASE IF EXISTS " + base);
			sql.execute("CREATE DATABASE " + base);
		} catch (SQLException e) {
			throw new IllegalStateException("No se pudo crear la base " + base, e);
		}
		return servidor.getJdbcUrl().replace("/" + servidor.getDatabaseName(), "/" + base);
	}
}
