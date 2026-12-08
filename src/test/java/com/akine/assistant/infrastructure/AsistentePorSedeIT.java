package com.akine.assistant.infrastructure;

import com.akine.testsupport.InsertarConId;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** #254: filtros en la base real, incluso si el SELECT del modelo omite la sede. */
class AsistentePorSedeIT {

	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse("pgvector/pgvector:0.8.1-pg18-trixie").asCompatibleSubstituteFor("postgres"));
	private static final AtomicLong SECUENCIA = new AtomicLong(82540000L);
	private static HikariDataSource pool;
	private static JdbcTemplate jdbc;
	private static JdbcLectorDeVistas lector;
	private long org;
	private long sedeA;
	private long sedeB;
	private long practica;
	private long ofertaA;
	private long ofertaB;
	private long persona;
	private long historia;
	private long casoA;
	private long casoB;

	@BeforeAll
	static void iniciar() {
		POSTGRES.start();
		HikariConfig config = new HikariConfig();
		config.setJdbcUrl(POSTGRES.getJdbcUrl());
		config.setUsername(POSTGRES.getUsername());
		config.setPassword(POSTGRES.getPassword());
		// Una conexion fuerza que todos los cambios de contexto reciclen la misma sesion SQL.
		config.setMaximumPoolSize(1);
		pool = new HikariDataSource(config);
		Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
				POSTGRES.getPassword()).load().migrate();
		jdbc = new JdbcTemplate(pool);
		lector = new JdbcLectorDeVistas(jdbc, new DataSourceTransactionManager(pool), 5000);
	}

	@AfterAll
	static void detener() {
		if (pool != null) pool.close();
		POSTGRES.stop();
	}

	@BeforeEach
	void datos() {
		org = SECUENCIA.incrementAndGet();
		jdbc.update("INSERT INTO organization(id,name,slug,timezone,created_at,updated_at) "
				+ "VALUES (?, 'Organizacion sintetica', ?, 'UTC',now(),now())", org, "org-" + org);
		sedeA = sede("Sede A");
		sedeB = sede("Sede B");
		// V86: la oferta individual es una practica del centro (practica_id, sin servicio ni sede). La misma
		// oferta vale en las dos sedes.
		long especialidad = id("INSERT INTO especialidad(organization_id,codigo,name,valid_from,active,version,"
				+ "created_at,updated_at) VALUES (?,?,'Especialidad sintetica','2020-01-01',true,0,now(),now())",
				org, "E" + org);
		practica = id("INSERT INTO practica(organization_id,especialidad_id,codigo,name,valid_from,active,version,"
				+ "created_at,updated_at) VALUES (?,?,?,'Practica sintetica','2020-01-01',true,0,now(),now())",
				org, especialidad, "P" + org);
		ofertaA = oferta(sedeA, practica);
		ofertaB = oferta(sedeB, practica);
		persona = id("INSERT INTO persona(organization_id,tipo_documento,numero_documento,documento_clave,"
				+ "apellido,nombre,apellido_clave,nombre_clave,created_at,updated_at) "
				+ "VALUES (?,'DNI',?,?,'Sintetica','Paciente','SINTETICA','PACIENTE',now(),now())",
				org, String.valueOf(org), String.valueOf(org));
		historia = id("INSERT INTO historia_clinica(organization_id,persona_id,abierta_en,abierta_por,created_at,updated_at) "
				+ "VALUES (?,?,now(),1,now(),now())", org, persona);
		casoA = caso(sedeA, ofertaA, 1);
		casoB = caso(sedeB, ofertaB, 2);
		for (long caso : List.of(casoA, casoB)) {
			id("INSERT INTO plan_tratamiento(organization_id,caso_clinico_id,numero_plan,estado,creado_en,"
					+ "creado_por,created_at,updated_at) VALUES (?,?,1,'BORRADOR',now(),1,now(),now())", org, caso);
		}
		id("INSERT INTO historia_clinica_antecedente(organization_id,historia_clinica_id,tipo,descripcion,"
				+ "registrado_en,registrado_por,created_at,updated_at) "
				+ "VALUES (?,?,'ALERGIA','Antecedente sintetico',now(),1,now(),now())", org, historia);
	}

	@Test
	void consultas_sin_where_y_agregados_solo_ven_la_sede_activa() {
		for (String vista : List.of("casos", "clinico_casos", "clinico_planes")) {
			assertThat(leer("SELECT * FROM " + vista, sedeA)).hasSize(1);
			assertThat(leer("SELECT count(*) AS total FROM " + vista, sedeA).getFirst().get("total"))
					.isEqualTo(1L);
		}
		assertThat(leer("SELECT caso_id FROM clinico_casos", sedeA).getFirst().get("caso_id")).isEqualTo(casoA);
		assertThat(leer("SELECT caso_id FROM clinico_planes", sedeB).getFirst().get("caso_id")).isEqualTo(casoB);
	}

	@Test
	void un_id_explicito_de_otra_sede_no_abre_el_filtro() {
		for (String vista : List.of("casos", "clinico_casos", "clinico_planes")) {
			assertThat(leer("SELECT * FROM " + vista + " WHERE caso_id = " + casoB, sedeA)).isEmpty();
		}
	}

	@Test
	void cambiar_contexto_recicla_la_conexion_sin_conservar_el_anterior() {
		for (long sede : List.of(sedeA, sedeB, sedeA)) {
			assertThat(leer("SELECT caso_id FROM casos", sede).getFirst().get("caso_id"))
					.isEqualTo(sede == sedeA ? casoA : casoB);
			assertThat(jdbc.queryForList("SELECT * FROM asistente_sql.clinico_casos")).isEmpty();
		}
	}

	@Test
	void otra_organizacion_o_una_sede_sin_vinculo_no_ven_datos() {
		long sinVinculo = sede("Sin vinculo");
		for (String vista : List.of("casos", "clinico_casos", "clinico_planes", "clinico_antecedentes")) {
			assertThat(lector.leer("SELECT * FROM " + vista, org + 999999, sedeA, ZoneId.of("UTC"), 50)).isEmpty();
			assertThat(leer("SELECT * FROM " + vista, sinVinculo)).isEmpty();
		}
	}

	@Test
	void antecedentes_compartidos_requieren_vinculo_local_y_no_reciben_sede_ficticia() {
		assertThat(leer("SELECT * FROM clinico_antecedentes", sedeA)).hasSize(1);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sedeB)).hasSize(1);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede("Sin vinculo"))).isEmpty();
		assertThat(leer("SELECT * FROM clinico_antecedentes", sedeA).getFirst())
				.containsKeys("origen", "revisado_en", "zona", "anio").doesNotContainKey("consultorio_id");
	}

	@Test
	void turno_vigente_vincula_antecedentes_pero_cancelado_o_borrado_no() {
		long sede = sede("Con turno");
		long turno = id("INSERT INTO turno(organization_id,consultorio_id,oferta_id,persona_id,inicio,fin,"
				+ "estado,reservado_por_cuenta_id,reservado_en) "
				+ "VALUES (?,?,?,?,now(),now()+interval '1 hour','RESERVADO',1,now())", org, sede, oferta(sede, practica), persona);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).hasSize(1);
		jdbc.update("UPDATE turno SET estado='CANCELADO',cancelado_en=now(),cancelado_por_cuenta_id=1,"
				+ "motivo_cancelacion='Prueba' WHERE id=?", turno);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).isEmpty();
		jdbc.update("UPDATE turno SET estado='CONFIRMADO',cancelado_en=null,cancelado_por_cuenta_id=null,"
				+ "motivo_cancelacion=null WHERE id=?", turno);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).hasSize(1);
		jdbc.update("UPDATE turno SET deleted_at=now() WHERE id=?", turno);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).isEmpty();
	}

	@Test
	void sesion_local_vincula_antecedentes_pero_borrada_no() {
		long sede = sede("Con sesion");
		long sesion = id("INSERT INTO sesion(organization_id,consultorio_id,historia_clinica_id,oferta_id,"
				+ "profesional_membership_id,estado,iniciada_en,iniciada_por_cuenta_id) "
				+ "VALUES (?,?,?,?,1,'BORRADOR',now(),1)", org, sede, historia, oferta(sede, practica));
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).hasSize(1);
		jdbc.update("UPDATE sesion SET deleted_at=now() WHERE id=?", sesion);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sede)).isEmpty();
	}

	@Test
	void reemplaza_la_vista_ampliada_de_v78_sin_perder_columnas() throws Exception {
		// Forma de antecedentes de la V78 local: nueve columnas y alcance organizacional.
		jdbc.execute("CREATE OR REPLACE VIEW asistente_sql.clinico_antecedentes WITH (security_barrier=true) AS "
				+ "SELECT an.id AS antecedente_id,hc.persona_id,an.tipo,an.descripcion,an.registrado_en,"
				+ "an.origen,an.revisado_en,an.zona,an.anio FROM historia_clinica_antecedente an "
				+ "JOIN historia_clinica hc ON hc.id=an.historia_clinica_id AND hc.organization_id=an.organization_id "
				+ "WHERE an.organization_id=asistente_sql.org() AND an.deleted_at IS NULL AND hc.deleted_at IS NULL");
		long sinVinculo = sede("Sin vinculo V78");
		assertThat(leer("SELECT * FROM clinico_antecedentes", sinVinculo)).hasSize(1);
		try (var conexion = pool.getConnection()) {
			ScriptUtils.executeSqlScript(conexion,
					new ClassPathResource("db/migration/V80__asistente_clinico_acotado_a_sede.sql"));
		}
		assertThat(leer("SELECT * FROM clinico_antecedentes", sinVinculo)).isEmpty();
		assertThat(leer("SELECT * FROM clinico_antecedentes", sedeA).getFirst())
				.containsKeys("origen", "revisado_en", "zona", "anio");
	}

	@Test
	void bajas_logicas_no_exponen_antecedentes_ni_la_historia_borrada() {
		jdbc.update("UPDATE historia_clinica_antecedente SET active=false,deleted_at=now(),"
				+ "deactivation_reason='Prueba' WHERE historia_clinica_id=?", historia);
		assertThat(leer("SELECT * FROM clinico_antecedentes", sedeA)).isEmpty();
		jdbc.update("UPDATE historia_clinica SET active=false,deleted_at=now(),deactivation_reason='Prueba' WHERE id=?", historia);
		for (String vista : List.of("casos", "clinico_casos", "clinico_planes")) {
			assertThat(leer("SELECT * FROM " + vista, sedeA)).isEmpty();
		}
	}

	private List<Map<String, Object>> leer(String sql, long sede) {
		return lector.leer(sql, org, sede, ZoneId.of("UTC"), 50);
	}

	private long sede(String nombre) {
		return id("INSERT INTO consultorio(organization_id,name,timezone,active,version,created_at,updated_at) "
				+ "VALUES (?,?,'UTC',true,0,now(),now())", org, nombre);
	}

	/** V86: la práctica es del centro, sin sede; la misma oferta sirve a todas las sedes. */
	private long oferta(long sede, long practica) {
		List<Long> existente = jdbc.queryForList("SELECT id FROM oferta_servicio_consultorio WHERE organization_id=? "
				+ "AND practica_id=? AND consultorio_id IS NULL AND active", Long.class, org, practica);
		if (!existente.isEmpty()) {
			return existente.getFirst();
		}
		return id("INSERT INTO oferta_servicio_consultorio(organization_id,practica_id,nombre_comercial,"
				+ "modalidad,duracion_minutos,capacidad,precio_base,moneda,admite_obra_social,requiere_caso_clinico,"
				+ "genera_registro_clinico,requiere_profesional,requiere_espacio,vigencia_desde,active,version,created_at,updated_at) "
				+ "VALUES (?,?,'Oferta sintetica','INDIVIDUAL',60,1,100,'ARS',false,false,false,true,false,"
				+ "CURRENT_DATE,true,0,now(),now())", org, practica);
	}

	private long caso(long sede, long oferta, int numero) {
		return id("INSERT INTO caso_clinico(organization_id,historia_clinica_id,numero_caso,oferta_id,oferta_consultorio_id,"
				+ "diagnostico_presuntivo,estado,abierto_en,abierto_por,version,created_at,updated_at) "
				+ "VALUES (?,?,?,?,?,'Diagnostico sintetico','ACTIVO',now(),1,0,now(),now())",
				org, historia, numero, oferta, sede);
	}

	private long id(String sql, Object... args) {
		return InsertarConId.insertar(jdbc, sql, args);
	}
}
