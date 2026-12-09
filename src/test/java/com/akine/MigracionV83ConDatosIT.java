package com.akine;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #282: la V83 tiene que entrar en una base que ya tiene ofertas individuales, turnos y precios.
 *
 * <p>Los otros tests de integracion arrancan de una base vacia y siembran despues de migrar, asi que
 * no ven este caso. Aca se migra hasta la V82, se cargan datos como los de la base de prueba del
 * servidor (tres ofertas individuales sobre el mismo servicio, con turnos y precios distintos, y una
 * clase) y se aplica de la V83 en adelante.
 */
class MigracionV83ConDatosIT {

	private static final AtomicInteger BASES = new AtomicInteger();
	private static final BigDecimal CINCUENTA = new BigDecimal("50.00");

	@Test
	void baseVaciaSigueMigrando() {
		JdbcTemplate jdbc = jdbc(baseNueva());
		Flyway flyway = flyway(jdbc, null);

		flyway.migrate();

		assertThat(flyway.info().current().getVersion())
				.isEqualTo(flyway.info().all()[flyway.info().all().length - 1].getVersion());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM practica WHERE codigo LIKE 'V83\\_OFERTA\\_%'", Long.class)).isZero();
	}

	@Test
	void baseConOfertasIndividualesNoPierdeNada() {
		JdbcTemplate jdbc = jdbc(baseNueva());
		flyway(jdbc, "82").migrate();
		Datos d = sembrar(jdbc);

		Flyway completo = flyway(jdbc, null);
		completo.migrate();

		assertThat(completo.info().current().getVersion()).isGreaterThanOrEqualTo(MigrationVersion.fromVersion("87"));

		// Ninguna oferta se borra.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM oferta_servicio_consultorio WHERE organization_id = ?",
				Long.class, d.org)).isEqualTo(6L);

		long kinSesion = practicaGlobal(jdbc, "KIN_SESION");
		long kinLinfatico = practicaGlobal(jdbc, "KIN_LINFATICO");
		assertThat(practicaDe(jdbc, d.general)).isEqualTo(kinSesion);
		assertThat(practicaDe(jdbc, d.drenaje)).isEqualTo(kinLinfatico);
		assertThat(practicaDe(jdbc, d.generalNorte)).isEqualTo(kinSesion);

		// Sin equivalente, y la que choca con otra de la misma sede: practica propia del centro.
		long rehab = practicaDe(jdbc, d.rehab);
		long fisio = practicaDe(jdbc, d.fisio);
		for (long propia : List.of(rehab, fisio)) {
			Map<String, Object> fila = jdbc.queryForMap(
					"SELECT organization_id, tipo, active FROM practica WHERE id = ?", propia);
			assertThat(fila).containsEntry("organization_id", d.org).containsEntry("tipo", "PRACTICA")
					.containsEntry("active", true);
		}
		assertThat(nombre(jdbc, rehab)).isEqualTo("Rehabilitación deportiva");
		assertThat(nombre(jdbc, fisio)).isEqualTo("Fisiokinesioterapia");

		// Las individuales quedan sin servicio; la clase conserva el suyo y deja la obra social.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM oferta_servicio_consultorio WHERE organization_id = ? "
				+ "AND modalidad = 'INDIVIDUAL' AND (servicio_id IS NOT NULL OR practica_id IS NULL)",
				Long.class, d.org)).isZero();
		Map<String, Object> clase = jdbc.queryForMap(
				"SELECT servicio_id, practica_id, admite_obra_social FROM oferta_servicio_consultorio WHERE id = ?",
				d.clase);
		assertThat(clase).containsEntry("servicio_id", d.servicioGrupal).containsEntry("admite_obra_social", false);
		assertThat(clase.get("practica_id")).isNull();

		// Turnos: ninguno se pierde y cada uno apunta a la practica de su oferta.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM turno WHERE organization_id = ?", Long.class, d.org))
				.isEqualTo(d.turnos);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM turno t JOIN oferta_servicio_consultorio o "
				+ "ON o.id = t.oferta_id WHERE t.organization_id = ? AND o.modalidad = 'INDIVIDUAL' "
				+ "AND t.practica_id IS DISTINCT FROM o.practica_id", Long.class, d.org)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM turno WHERE oferta_id = ? AND practica_id = ?",
				Long.class, d.rehab, rehab)).isEqualTo(3L);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM turno WHERE oferta_id = ? AND practica_id IS NULL",
				Long.class, d.clase)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT practica_id FROM turno_serie WHERE id = ?", Long.class, d.serie))
				.isEqualTo(rehab);
		assertThat(jdbc.queryForObject("SELECT practica_id FROM lista_espera_turno WHERE id = ?", Long.class,
				d.espera)).isEqualTo(kinLinfatico);

		// V86: la segunda "Kinesiologia general" (otra sede) queda de baja logica, con sus turnos.
		assertThat(jdbc.queryForObject("SELECT active FROM oferta_servicio_consultorio WHERE id = ?",
				Boolean.class, d.generalNorte)).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM turno WHERE oferta_id = ? AND practica_id = ?",
				Long.class, d.generalNorte, kinSesion)).isEqualTo(1L);

		// Precios: el arancel existente no se pisa; las practicas nuevas toman el precio de su oferta.
		assertThat(arancel(jdbc, d.org, kinSesion)).isEqualByComparingTo("18000");
		assertThat(arancel(jdbc, d.org, kinLinfatico)).isEqualByComparingTo("20000");
		assertThat(arancel(jdbc, d.org, rehab)).isEqualByComparingTo("24000");
		assertThat(arancel(jdbc, d.org, fisio)).isEqualByComparingTo("15000");
		assertThat(jdbc.queryForObject("SELECT precio_base FROM oferta_servicio_consultorio WHERE id = ?",
				BigDecimal.class, d.drenaje)).isEqualByComparingTo("19000");

		// Reglas: la del servicio individual pasa a sus cuatro practicas; la de la clase se borra.
		List<Long> practicasConRegla = jdbc.queryForList("SELECT practica_id FROM regla_cobertura "
				+ "WHERE organization_id = ? ORDER BY practica_id", Long.class, d.org);
		assertThat(practicasConRegla).containsExactlyInAnyOrder(kinSesion, kinLinfatico, rehab, fisio);
		assertThat(jdbc.queryForList("SELECT valor FROM regla_cobertura WHERE organization_id = ?",
				BigDecimal.class, d.org)).allSatisfy(valor -> assertThat(valor).isEqualByComparingTo(CINCUENTA));
	}

	// ---------------------------------------------------------------------------------------------

	private record Datos(long org, long servicioGrupal, long general, long rehab, long drenaje, long fisio,
			long generalNorte, long clase, long serie, long espera, long turnos) {
	}

	private static Datos sembrar(JdbcTemplate jdbc) {
		long org = id(jdbc, "INSERT INTO organization(name,slug,timezone,created_at,updated_at) "
				+ "VALUES ('Centro Demo Kinesio','centro-demo-282','America/Argentina/Buenos_Aires',now(),now()) RETURNING id");
		long centro = sede(jdbc, org, "Sede Centro");
		long norte = sede(jdbc, org, "Sede Norte");
		long servicio = jdbc.queryForObject("SELECT id FROM servicio WHERE organization_id IS NULL "
				+ "AND codigo = 'ACONDICIONAMIENTO_FISICO_CARDIOPULMONAR' AND active", Long.class);
		long servicioGrupal = jdbc.queryForObject("SELECT min(id) FROM servicio WHERE organization_id IS NULL "
				+ "AND modalidad_default = 'GRUPAL' AND active", Long.class);
		long kinSesion = practicaGlobal(jdbc, "KIN_SESION");

		long general = oferta(jdbc, org, centro, servicio, "Kinesiología general", "INDIVIDUAL", "18000");
		long rehab = oferta(jdbc, org, centro, servicio, "Rehabilitación deportiva", "INDIVIDUAL", "24000");
		long drenaje = oferta(jdbc, org, centro, servicio, "Drenaje linfático", "INDIVIDUAL", "19000");
		long fisio = oferta(jdbc, org, centro, servicio, "Fisiokinesioterapia", "INDIVIDUAL", "15000");
		long generalNorte = oferta(jdbc, org, norte, servicio, "Kinesiología general", "INDIVIDUAL", "21000");
		long clase = oferta(jdbc, org, centro, servicioGrupal, "Pilates reformer", "GRUPAL", "9000");

		// Todas tenian la misma practica principal, como en la base del servidor.
		for (long oferta : List.of(general, rehab, drenaje, fisio, generalNorte)) {
			long sede = oferta == generalNorte ? norte : centro;
			jdbc.update("INSERT INTO oferta_practica(organization_id,consultorio_id,oferta_id,practica_id,principal,"
					+ "created_at,updated_at) VALUES (?,?,?,?,true,now(),now())", org, sede, oferta, kinSesion);
		}
		jdbc.update("INSERT INTO oferta_precio_particular(organization_id,consultorio_id,oferta_id,importe,moneda,"
				+ "vigencia_desde,created_at,updated_at) VALUES (?,?,?,20000,'ARS',CURRENT_DATE - 30,now(),now())",
				org, centro, drenaje);
		jdbc.update("INSERT INTO practica_arancel(organization_id,practica_id,servicio_id,importe,moneda,created_at,"
				+ "updated_at) VALUES (?,?,?,18000,'ARS',now(),now())", org, kinSesion, servicio);

		long financiador = id(jdbc, "INSERT INTO financiador(organization_id,codigo,nombre,tipo,created_at,updated_at) "
				+ "VALUES (?,'OSDE','OSDE','PREPAGA',now(),now()) RETURNING id", org);
		for (long s : List.of(servicio, servicioGrupal)) {
			jdbc.update("INSERT INTO regla_cobertura(organization_id,financiador_id,servicio_id,tipo,valor,vigencia_desde,"
					+ "created_at,updated_at) VALUES (?,?,?,'PORCENTAJE',50,'2026-01-01',now(),now())",
					org, financiador, s);
		}

		long persona = id(jdbc, "INSERT INTO persona(organization_id,apellido,nombre,apellido_clave,nombre_clave,"
				+ "created_at,updated_at) VALUES (?,'Paciente','Prueba','PACIENTE','PRUEBA',now(),now()) RETURNING id", org);
		long turnos = 0;
		int dia = 0;
		for (long oferta : List.of(general, rehab, rehab, rehab, drenaje, fisio, generalNorte, clase)) {
			long sede = oferta == generalNorte ? norte : centro;
			jdbc.update("INSERT INTO turno(organization_id,consultorio_id,oferta_id,persona_id,inicio,fin,estado,"
					+ "reservado_por_cuenta_id,reservado_en,created_at,updated_at) VALUES (?,?,?,?,"
					+ "timestamptz '2026-11-02 13:00Z' + make_interval(days => ?),"
					+ "timestamptz '2026-11-02 14:00Z' + make_interval(days => ?),'RESERVADO',1,now(),now(),now())",
					org, sede, oferta, persona, dia, dia);
			dia++;
			turnos++;
		}
		long serie = id(jdbc, "INSERT INTO turno_serie(organization_id,consultorio_id,oferta_id,persona_id,frecuencia,"
				+ "dias_semana,hora_local,fecha_desde,cantidad,timezone,cantidad_generada,creada_por_cuenta_id,creada_en,"
				+ "created_at,updated_at) VALUES (?,?,?,?,'SEMANAL','MON','10:00','2026-12-01',4,"
				+ "'America/Argentina/Buenos_Aires',4,1,now(),now(),now()) RETURNING id", org, centro, rehab, persona);
		long espera = id(jdbc, "INSERT INTO lista_espera_turno(organization_id,consultorio_id,persona_id,oferta_id,"
				+ "fecha_desde,fecha_hasta,creada_por_cuenta_id,creada_en) "
				+ "VALUES (?,?,?,?,'2026-12-01','2026-12-31',1,now()) RETURNING id",
				org, centro, persona, drenaje);
		return new Datos(org, servicioGrupal, general, rehab, drenaje, fisio, generalNorte, clase, serie, espera,
				turnos);
	}

	private static long sede(JdbcTemplate jdbc, long org, String nombre) {
		return id(jdbc, "INSERT INTO consultorio(organization_id,name,timezone,created_at,updated_at) "
				+ "VALUES (?,?,'America/Argentina/Buenos_Aires',now(),now()) RETURNING id", org, nombre);
	}

	private static long oferta(JdbcTemplate jdbc, long org, long sede, long servicio, String nombre, String modalidad,
			String precio) {
		boolean grupal = "GRUPAL".equals(modalidad);
		return id(jdbc, "INSERT INTO oferta_servicio_consultorio(organization_id,consultorio_id,servicio_id,"
				+ "nombre_comercial,modalidad,duracion_minutos,capacidad,precio_base,moneda,admite_obra_social,"
				+ "requiere_caso_clinico,genera_registro_clinico,requiere_profesional,requiere_espacio,vigencia_desde,"
				+ "created_at,updated_at) VALUES (?,?,?,?,?,60,?,?,'ARS',true,false,true,true,true,'2026-01-01',"
				+ "now(),now()) RETURNING id",
				org, sede, servicio, nombre, modalidad, grupal ? 6 : 1, new BigDecimal(precio));
	}

	private static long practicaGlobal(JdbcTemplate jdbc, String codigo) {
		return jdbc.queryForObject("SELECT id FROM practica WHERE organization_id IS NULL AND codigo = ? "
				+ "AND deleted_at IS NULL", Long.class, codigo);
	}

	private static long practicaDe(JdbcTemplate jdbc, long oferta) {
		return jdbc.queryForObject("SELECT practica_id FROM oferta_servicio_consultorio WHERE id = ?", Long.class,
				oferta);
	}

	private static String nombre(JdbcTemplate jdbc, long practica) {
		return jdbc.queryForObject("SELECT name FROM practica WHERE id = ?", String.class, practica);
	}

	private static BigDecimal arancel(JdbcTemplate jdbc, long org, long practica) {
		return jdbc.queryForObject("SELECT importe FROM practica_arancel WHERE organization_id = ? AND practica_id = ?",
				BigDecimal.class, org, practica);
	}

	private static long id(JdbcTemplate jdbc, String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private static Flyway flyway(JdbcTemplate jdbc, String hasta) {
		var config = Flyway.configure().dataSource(jdbc.getDataSource()).locations("classpath:db/migration");
		if (hasta != null) {
			config.target(MigrationVersion.fromVersion(hasta));
		}
		return config.load();
	}

	private static JdbcTemplate jdbc(String url) {
		PostgreSQLContainer servidor = TestcontainersConfiguration.servidor();
		return new JdbcTemplate(new DriverManagerDataSource(url, servidor.getUsername(), servidor.getPassword()));
	}

	/** Una base descartable en el servidor compartido de los tests. */
	private static String baseNueva() {
		PostgreSQLContainer servidor = TestcontainersConfiguration.servidor();
		servidor.start();
		String base = "akine_v83_" + BASES.incrementAndGet();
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
