package com.akine.scheduling;

import com.akine.TestcontainersConfiguration;
import com.akine.scheduling.AgendaFixtures.Fixture;
import com.akine.scheduling.application.AltaDeSerieCommand;
import com.akine.scheduling.application.SerieDeTurnosService;
import com.akine.scheduling.application.SeriePagina;
import com.akine.scheduling.application.SerieResumenView;
import com.akine.scheduling.domain.ReglaDeRecurrencia;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de la bandeja de series de turnos: varias palabras se combinan con Y, cada
 * una contra apellido, nombre y documento del paciente, oferta y profesional, sin mayusculas ni
 * acentos. Los datos de los otros modulos se leen por su spi, asi que va contra la base real.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaSchedulingIT {

	private static final LocalDate PRIMER_LUNES = LocalDate.of(2027, 3, 8);

	@Autowired private SerieDeTurnosService serieService;
	@Autowired private JdbcTemplate jdbc;

	private AgendaFixtures fixtures;

	@BeforeEach
	void preparar() {
		fixtures = new AgendaFixtures(jdbc);
	}

	private long serie(Fixture f, long personaId, int hora) {
		return serieService.crear(f.actor(), f.consultorioId(),
				new AltaDeSerieCommand(f.ofertaId(), personaId, f.profesionalMembershipId(),
						new ReglaDeRecurrencia(Set.of(DayOfWeek.MONDAY), LocalTime.of(hora, 0), PRIMER_LUNES, null, 2),
						null)).serie().id();
	}

	private List<Long> buscar(Fixture f, String q) {
		SeriePagina pagina = serieService.listar(f.actor(), f.consultorioId(), null, null, q, Optional.empty(), 0, 50);
		return pagina.contenido().stream().map(SerieResumenView::id).toList();
	}

	@Test
	@DisplayName("series: varias palabras Y entre apellido, nombre, DNI, oferta y profesional, con otras mayusculas y tildes")
	void varias_palabras_y() {
		Fixture f = fixtures.crear(1);
		jdbc.update("""
				UPDATE persona SET apellido = 'Gómez', nombre = 'Ángel', apellido_clave = 'GOMEZ', nombre_clave = 'ANGEL',
				       tipo_documento = 'DNI', numero_documento = '30111222', documento_clave = '30111222'
				 WHERE id = ?""", f.personaA());
		jdbc.update("UPDATE oferta_servicio_consultorio SET nombre_comercial = 'Rehabilitación Postural' WHERE id = ?",
				f.ofertaId());
		jdbc.update("""
				UPDATE cuenta SET nombre = 'Ramón', apellido = 'Ñoquis'
				 WHERE id = (SELECT account_id FROM membership WHERE id = ?)""", f.profesionalMembershipId());
		long deA = serie(f, f.personaA(), 9);
		long deB = serie(f, f.personaB(), 11);

		assertThat(buscar(f, "angel gomez")).containsExactly(deA);
		assertThat(buscar(f, "GÓMEZ ÁNGEL")).containsExactly(deA);
		assertThat(buscar(f, "gomez 30111222")).containsExactly(deA);
		assertThat(buscar(f, "ANGEL postural NOQUIS")).containsExactly(deA);
		assertThat(buscar(f, "rehabilitacion RAMON")).containsExactlyInAnyOrder(deA, deB);
		assertThat(buscar(f, "NOQUIS postural")).containsExactlyInAnyOrder(deA, deB);
		assertThat(buscar(f, "gomez ramon")).containsExactly(deA);
		assertThat(buscar(f, "gomez perez")).isEmpty();
		assertThat(buscar(f, "angel zzzz")).isEmpty();
		assertThat(buscar(f, "zzzz")).isEmpty();
		assertThat(buscar(f, null)).containsExactlyInAnyOrder(deA, deB);
	}

	@Test
	@DisplayName("series: 'Apellido, Nombre' con coma y 'DNI 123...' con el prefijo encuentran a la persona")
	void coma_y_prefijo_de_documento() {
		Fixture f = fixtures.crear(1);
		jdbc.update("""
				UPDATE persona SET apellido = 'G\u00f3mez', nombre = 'Mart\u00edna', apellido_clave = 'GOMEZ',
				       nombre_clave = 'MARTINA', tipo_documento = 'DNI', numero_documento = '30999888',
				       documento_clave = '30999888' WHERE id = ?""", f.personaA());
		long deA = serie(f, f.personaA(), 9);
		long deB = serie(f, f.personaB(), 11);

		assertThat(buscar(f, "gomez, martina")).containsExactly(deA);
		assertThat(buscar(f, "G\u00d3MEZ,Mart\u00cdna")).containsExactly(deA);
		assertThat(buscar(f, "DNI 30999888")).containsExactly(deA);
		assertThat(buscar(f, "dni30999888")).containsExactly(deA);
		assertThat(buscar(f, "DNI 11111111")).isEmpty();
		assertThat(buscar(f, null)).containsExactlyInAnyOrder(deA, deB);
	}
}
