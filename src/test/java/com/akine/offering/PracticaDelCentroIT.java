package com.akine.offering;

import com.akine.TestcontainersConfiguration;
import com.akine.offering.application.OfertaAltaCommand;
import com.akine.offering.application.OfertaService;
import com.akine.offering.application.OfertaView;
import com.akine.offering.application.OperatingActor;
import com.akine.offering.domain.exception.PracticaYaHabilitadaEnSedeException;
import com.akine.scheduling.AgendaFixtures;
import com.akine.scheduling.AgendaFixtures.Fixture;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.application.TurnoView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V86: la práctica es del centro. Se carga una vez, sin sede propia, y se reserva en cualquier sede
 * de la organización con un profesional de esa sede. Cargarla de nuevo, desde otra sede, es 409.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PracticaDelCentroIT {

	private static final LocalDate LUNES = LocalDate.of(2027, 3, 8);

	@Autowired private OfertaService ofertas;
	@Autowired private TurnoService turnos;
	@Autowired private JdbcTemplate jdbc;

	@Test
	@DisplayName("una práctica del centro se reserva en dos sedes, y cargarla otra vez desde la segunda es 409")
	void practica_del_centro_vale_en_dos_sedes_y_no_se_duplica() {
		AgendaFixtures fixtures = new AgendaFixtures(jdbc);
		Fixture sedeA = fixtures.crear(1);
		Fixture sedeB = fixtures.agregarSede(sedeA);
		// La práctica del centro la gestiona quien administra TODA la organización (V86): el
		// ORG_ADMIN de la sede A pasa a alcance de organización, como el fundador del onboarding.
		deOrganizacion(sedeA);
		long practicaId = jdbc.queryForObject(
				"SELECT id FROM practica WHERE codigo = 'KIN_EVAL' AND organization_id IS NULL", Long.class);

		OfertaView practica = ofertas.crear(actorDeOffering(sedeA), sedeA.organizationId(),
				sedeA.consultorioId(), alta(null, practicaId));

		assertThat(practica.consultorioId()).isNull();
		assertThat(jdbc.queryForObject(
				"SELECT consultorio_id FROM oferta_servicio_consultorio WHERE id = ?", Long.class, practica.id()))
				.isNull();

		TurnoView enA = reservar(sedeA, practica.id(), sedeA.personaA());
		TurnoView enB = reservar(sedeB, practica.id(), sedeB.personaA());
		assertThat(enA.consultorioId()).isEqualTo(sedeA.consultorioId());
		assertThat(enB.consultorioId()).isEqualTo(sedeB.consultorioId());
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(DISTINCT consultorio_id) FROM turno WHERE oferta_id = ?", Long.class, practica.id()))
				.isEqualTo(2L);

		// Con otro nombre comercial, para que choque el unique de la práctica y no el del nombre.
		assertThatThrownBy(() -> ofertas.crear(actorDeOffering(sedeB), sedeB.organizationId(),
				sedeB.consultorioId(), alta("Evaluación (segunda sede)", practicaId)))
				.isInstanceOf(PracticaYaHabilitadaEnSedeException.class);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM oferta_servicio_consultorio
				 WHERE organization_id = ? AND practica_id = ? AND deleted_at IS NULL
				""", Long.class, sedeA.organizationId(), practicaId)).isEqualTo(1L);
	}

	private void deOrganizacion(Fixture sede) {
		jdbc.update("UPDATE membership SET consultorio_id = NULL WHERE account_id = ? AND consultorio_id = ?",
				sede.actor().accountId(), sede.consultorioId());
	}

	private static OfertaAltaCommand alta(String nombreComercial, long practicaId) {
		return new OfertaAltaCommand(
				null, nombreComercial, null, null, 45, null, null, null, null,
				null, null, null, true, null, null, null, practicaId);
	}

	private TurnoView reservar(Fixture sede, long ofertaId, long personaId) {
		Instant nueve = LUNES.atTime(9, 0).atZone(ZoneId.of(AgendaFixtures.ZONA)).toInstant();
		return turnos.reservar(sede.actor(), sede.consultorioId(), ofertaId,
				new ReservaCommand(personaId, nueve, sede.profesionalMembershipId(), null)).turno();
	}

	private static OperatingActor actorDeOffering(Fixture sede) {
		return new OperatingActor(sede.actor().accountId(), false, sede.organizationId(), sede.consultorioId());
	}
}
