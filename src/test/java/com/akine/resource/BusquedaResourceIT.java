package com.akine.resource;

import com.akine.TestcontainersConfiguration;
import com.akine.person.support.CoberturaFixtures;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import com.akine.resource.infrastructure.EspecialidadRepository;
import com.akine.resource.infrastructure.MedicionDefinicionRepository;
import com.akine.resource.infrastructure.NomencladorRepository;
import com.akine.resource.infrastructure.PracticaRepository;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de los catalogos (especialidades, practicas, nomencladores y definiciones de
 * medicion) contra PostgreSQL real, en el campo que se sumo: la descripcion. Complementa a
 * {@code CatalogosIT}, que prueba el circuito HTTP de altas, bajas y duenios.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaResourceIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private EspecialidadRepository especialidades;
	@Autowired private PracticaRepository practicas;
	@Autowired private NomencladorRepository nomencladores;
	@Autowired private MedicionDefinicionRepository mediciones;

	private long especialidad(long org, String codigo, String nombre, String descripcion) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO especialidad (organization_id, codigo, name, descripcion, valid_from, active,
				                          version, created_at, updated_at)
				VALUES (?, ?, ?, ?, '2020-01-01 00:00:00.000000', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", org, codigo, nombre, descripcion);
	}

	private long practica(long org, long especialidad, String codigo, String nombre, String descripcion) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO practica (organization_id, especialidad_id, codigo, name, descripcion, valid_from,
				                      active, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, '2020-01-01 00:00:00.000000', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", org, especialidad, codigo, nombre, descripcion);
	}

	private long nomenclador(long org, String codigo, String nombre, String descripcion) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO nomenclador (organization_id, codigo, name, descripcion, valid_from, active,
				                         version, created_at, updated_at)
				VALUES (?, ?, ?, ?, '2020-01-01 00:00:00.000000', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", org, codigo, nombre, descripcion);
	}

	private long medicion(long org, String codigo, String nombre, String descripcion) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO medicion_definicion (organization_id, codigo, name, descripcion, tipo, active,
				                                 version, created_at, updated_at)
				VALUES (?, ?, ?, ?, 'TEXTO', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", org, codigo, nombre, descripcion);
	}

	private static String patron(String q) {
		return TextoDeBusqueda.hay(q) ? TextoDeBusqueda.patronLike(q) : "%";
	}

	@Test
	@DisplayName("especialidades y practicas: q encuentra por descripcion con otras mayusculas y tildes, no trae la que no coincide, y sin texto trae todas")
	void especialidades_y_practicas_por_descripcion() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long a = especialidad(org, "ESP-A", "Primera", "Atención de columna y articulación");
		long b = especialidad(org, "ESP-B", "Segunda", "Otra cosa");
		long pa = practica(org, a, "PRA-A", "Sesión uno", "Ejercicio de ARTICULACIÓN del hombro");
		long pb = practica(org, a, "PRA-B", "Sesión dos", "Sin relación");

		assertThat(idsEsp(org, "ARTICULACION")).containsExactly(a);
		assertThat(idsEsp(org, "atención DE COLUMNA")).containsExactly(a);
		assertThat(idsEsp(org, "inexistente")).isEmpty();
		assertThat(idsEsp(org, null)).containsExactlyInAnyOrder(a, b);

		assertThat(idsPra(org, "articulacion del HOMBRO")).containsExactly(pa);
		assertThat(idsPra(org, "SIN RELACIÓN")).containsExactly(pb);
		assertThat(idsPra(org, "zzz")).isEmpty();
		assertThat(idsPra(org, null)).containsExactlyInAnyOrder(pa, pb);
	}

	private List<Long> idsEsp(long org, String q) {
		return especialidades.buscar(List.of(org), patron(q), -1).stream().map(e -> e.getId()).toList();
	}

	private List<Long> idsPra(long org, String q) {
		return practicas.buscar(List.of(org), patron(q), -1, -1L).stream().map(p -> p.getId()).toList();
	}

	@Test
	@DisplayName("nomencladores: q encuentra por descripcion con otras mayusculas y tildes, no trae el que no coincide, y sin texto trae todos")
	void nomencladores_por_descripcion() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long a = nomenclador(org, "NOM-A", "Nomenclador uno", "Códigos de Kinesiología motora");
		long b = nomenclador(org, "NOM-B", "Nomenclador dos", "Aranceles viejos");

		assertThat(idsNom(org, "KINESIOLOGIA MOTORA")).containsExactly(a);
		assertThat(idsNom(org, "códigos de")).containsExactly(a);
		assertThat(idsNom(org, "aranceles")).containsExactly(b);
		assertThat(idsNom(org, "zzz")).isEmpty();
		assertThat(idsNom(org, null)).containsExactlyInAnyOrder(a, b);
	}

	private List<Long> idsNom(long org, String q) {
		return nomencladores.buscar(List.of(org), patron(q), -1).stream().map(n -> n.getId()).toList();
	}

	@Test
	@DisplayName("definiciones de medicion: q encuentra por descripcion con otras mayusculas y tildes, no trae la que no coincide, y sin texto trae todas")
	void mediciones_por_descripcion() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long a = medicion(org, "MED-A", "Medicion uno", "Rango de movilidad de la rodilla");
		long b = medicion(org, "MED-B", "Medicion dos", "Dolor percibido");

		assertThat(idsMed(org, "MOVILIDAD DE LA RODILLA")).containsExactly(a);
		assertThat(idsMed(org, "dolor PERCIBIDO")).containsExactly(b);
		assertThat(idsMed(org, "zzz")).isEmpty();
		assertThat(idsMed(org, null)).containsExactlyInAnyOrder(a, b);
	}

	private List<Long> idsMed(long org, String q) {
		return mediciones.buscar(List.of(org), patron(q), -1).stream().map(m -> m.getId()).toList();
	}
}
