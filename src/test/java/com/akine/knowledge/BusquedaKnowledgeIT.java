package com.akine.knowledge;

import com.akine.TestcontainersConfiguration;
import com.akine.knowledge.domain.EstadoLibro;
import com.akine.knowledge.domain.Libro;
import com.akine.knowledge.infrastructure.LibroRepository;
import com.akine.person.support.CoberturaFixtures;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de la biblioteca contra PostgreSQL real, en los campos que se sumaron:
 * edicion, area y motivo de error (ademas de titulo y autores).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaKnowledgeIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private LibroRepository libros;

	private long libro(long org, String titulo, String edicion, String area, String estado, String motivoError) {
		String hash = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
		return InsertarConId.insertar(jdbc, """
				INSERT INTO libro (organization_id, titulo, edicion, area, storage_key, nombre_archivo,
				       content_type, tamano_bytes, hash_sha256, estado, motivo_error, activo,
				       declaracion_derechos_en, declaracion_derechos_por_cuenta_id, creado_por_cuenta_id,
				       version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'a.pdf', 'application/pdf', 10, ?, ?, ?, true, CURRENT_TIMESTAMP, 1, 1, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				org, titulo, edicion, area, UUID.randomUUID().toString().replace("-", "").substring(0, 32),
				hash, estado, motivoError);
	}

	private List<Long> buscar(long org, String q) {
		return libros.buscar(org, q, null, null, null, PageRequest.of(0, 50)).getContent().stream()
				.map(Libro::getId).toList();
	}

	@Test
	@DisplayName("libros: q encuentra por edicion, area y motivo de error con otras mayusculas y tildes; no trae el que no coincide")
	void libros_por_edicion_area_y_motivo() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long a = libro(org, "Manual uno", "Tercera edición revisada", "Traumatología", "LISTO", null);
		long b = libro(org, "Manual dos", "Primera", "Neurología", "ERROR", "No se pudo extraer el texto: PDF protegido");

		assertThat(buscar(org, "TERCERA EDICION")).containsExactly(a);
		assertThat(buscar(org, "traumatologia")).containsExactly(a);
		assertThat(buscar(org, "NEUROLOGÍA")).containsExactly(b);
		assertThat(buscar(org, "pdf PROTEGIDO")).containsExactly(b);
		assertThat(buscar(org, "no se pudo extraer")).containsExactly(b);
		assertThat(buscar(org, "cardiologia")).isEmpty();
	}

	@Test
	@DisplayName("libros: sin texto (null o en blanco) devuelve todos los de la organizacion y no los de otra")
	void libros_sin_texto_y_tenant() {
		var datos = new CoberturaFixtures(jdbc);
		long org = datos.organizacion();
		long ajena = datos.organizacion();
		long a = libro(org, "Manual uno", null, null, "LISTO", null);
		long b = libro(org, "Manual dos", null, null, "LISTO", null);
		libro(ajena, "Manual ajeno", "Edicion ajena", null, "LISTO", null);

		assertThat(buscar(org, null)).containsExactlyInAnyOrder(a, b);
		assertThat(buscar(org, "  ")).containsExactlyInAnyOrder(a, b);
		assertThat(buscar(org, "edicion ajena")).isEmpty();
		assertThat(libros.buscar(org, "manual", null, EstadoLibro.ERROR, null, PageRequest.of(0, 50)).getContent()).isEmpty();
	}

	@Test
	@DisplayName("libros: q encuentra por el estado como se ve (En cola, Con error, Inactivo), con otras mayusculas")
	void libros_por_estado_como_se_ve() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long enCola = libro(org, "Uno", null, null, "PENDIENTE", null);
		long conError = libro(org, "Dos", null, null, "ERROR", "falla");
		long listo = libro(org, "Tres", null, null, "LISTO", null);
		long inactivo = libro(org, "Cuatro", null, null, "LISTO", null);
		jdbc.update("UPDATE libro SET activo = false WHERE id = ?", inactivo);

		assertThat(buscar(org, "EN COLA")).containsExactly(enCola);
		assertThat(buscar(org, "con ERROR")).containsExactly(conError);
		assertThat(buscar(org, "listo")).containsExactlyInAnyOrder(listo);
		assertThat(buscar(org, "inactivo")).containsExactly(inactivo);
	}
}
