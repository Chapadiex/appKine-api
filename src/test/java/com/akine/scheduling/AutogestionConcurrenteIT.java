package com.akine.scheduling;

import com.akine.TestcontainersConfiguration;
import com.akine.scheduling.AgendaFixtures.Desenlace;
import com.akine.scheduling.AgendaFixtures.Fixture;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.domain.OrigenDeTurno;
import com.akine.scheduling.domain.exception.RecursoOcupadoException;
import com.akine.scheduling.domain.exception.SlotCompletoException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.spi.AutogestionDeTurnos;
import com.akine.scheduling.spi.AutogestionDeTurnos.TopeDeTurnosDelPortalException;
import com.akine.scheduling.spi.ReservaDelPaciente;
import com.akine.scheduling.spi.TurnoDelPaciente;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.List;
import java.util.UUID;

import static com.akine.scheduling.AgendaFixtures.causaEs;
import static com.akine.scheduling.AgendaFixtures.enParalelo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La reserva del paciente por el portal: mismo lock que recepcion, tope bajo el lock, nunca ajeno. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class AutogestionConcurrenteIT {

	private static final LocalDate LUNES = LocalDate.of(2027, 3, 1);

	@Autowired private AutogestionDeTurnos autogestion;
	@Autowired private TurnoService turnoService;
	@Autowired private JdbcTemplate jdbc;

	private AgendaFixtures fixtures;

	@BeforeEach
	void preparar() {
		fixtures = new AgendaFixtures(jdbc);
	}

	private static Instant alas(int hora, int minuto) {
		return LUNES.atTime(hora, minuto).atZone(ZoneId.of(AgendaFixtures.ZONA)).toInstant();
	}

	private TurnoDelPaciente reservar(Fixture f, long persona, Instant inicio, int tope) {
		return autogestion.reservar(new ReservaDelPaciente(f.organizationId(), f.consultorioId(), f.ofertaId(),
				persona, 900L + persona, inicio, f.profesionalMembershipId(), null, null, null, tope,
				UUID.randomUUID().toString()));
	}

	@Test
	@DisplayName("dos pacientes por la ultima plaza: entra uno y el otro recibe un 409 de agenda")
	void la_ultima_plaza() {
		Fixture f = fixtures.crear(1);
		List<Desenlace<TurnoDelPaciente>> desenlaces = enParalelo(List.of(
				() -> reservar(f, f.personaA(), alas(9, 0), 3),
				() -> reservar(f, f.personaB(), alas(9, 0), 3)));

		assertThat(desenlaces.stream().filter(d -> !d.fallo()).count()).as("%s", desenlaces).isEqualTo(1);
		assertThat(desenlaces.stream().filter(Desenlace::fallo).filter(d ->
				causaEs(d.error(), SlotCompletoException.class) || causaEs(d.error(), RecursoOcupadoException.class))
				.count()).as("%s", desenlaces).isEqualTo(1);
	}

	@Test
	@DisplayName("el mismo paciente, dos reservas a la vez con tope 1: queda una sola")
	void el_tope_bajo_el_lock() {
		Fixture f = fixtures.crear(5);
		List<Desenlace<TurnoDelPaciente>> desenlaces = enParalelo(List.of(
				() -> reservar(f, f.personaA(), alas(9, 0), 1),
				() -> reservar(f, f.personaA(), alas(11, 0), 1)));

		assertThat(desenlaces.stream().filter(d -> !d.fallo()).count()).as("%s", desenlaces).isEqualTo(1);
		assertThat(desenlaces.stream().filter(d -> d.fallo()
				&& causaEs(d.error(), TopeDeTurnosDelPortalException.class)).count()).as("%s", desenlaces).isEqualTo(1);
	}

	@Test
	@DisplayName("los turnos que dio recepcion no cuentan para el tope del portal; el del portal queda marcado")
	void recepcion_no_cuenta() {
		Fixture f = fixtures.crear(5);
		turnoService.reservar(f.actor(), f.consultorioId(), f.ofertaId(), new ReservaCommand(f.personaA(),
				alas(9, 0), f.profesionalMembershipId(), UUID.randomUUID().toString(), null, null, null, null,
				OrigenDeTurno.AGENDA, null));

		TurnoDelPaciente propio = reservar(f, f.personaA(), alas(11, 0), 1);
		assertThat(propio.origen()).isEqualTo("PORTAL");
		assertThat(autogestion.turnosDe(f.organizationId(), f.personaA(), alas(0, 0), alas(23, 0))).hasSize(2);
	}

	@Test
	@DisplayName("un paciente no cancela el turno de otro: 404 y el turno sigue vivo")
	void cancelar_ajeno() {
		Fixture f = fixtures.crear(5);
		TurnoDelPaciente deB = reservar(f, f.personaB(), alas(9, 0), 3);

		assertThatThrownBy(() -> autogestion.cancelar(f.organizationId(), f.personaA(), deB.id(), 1L))
				.isInstanceOf(TurnoNotAccessibleException.class);
		assertThat(jdbc.queryForObject("SELECT estado FROM turno WHERE id = ?", String.class, deB.id()))
				.isEqualTo("RESERVADO");

		TurnoDelPaciente cancelado = autogestion.cancelar(f.organizationId(), f.personaB(), deB.id(), 1L);
		assertThat(cancelado.estado()).isEqualTo("CANCELADO");
		assertThat(jdbc.queryForObject("SELECT origen_cancelacion FROM turno WHERE id = ?", String.class, deB.id()))
				.isEqualTo("PACIENTE");
	}
}
