package com.akine.offering;

import com.akine.TestcontainersConfiguration;
import com.akine.activity.ActividadItFixture.Desenlace;
import com.akine.activity.CarreraDirigida;
import com.akine.offering.application.OfertaAltaCommand;
import com.akine.offering.application.OfertaService;
import com.akine.offering.application.OfertaView;
import com.akine.offering.application.OperatingActor;
import com.akine.offering.domain.exception.PracticaYaHabilitadaEnSedeException;
import com.akine.scheduling.AgendaFixtures;
import com.akine.scheduling.AgendaFixtures.Fixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Review Focus 5 del plan "turno por práctica": dos altas simultáneas de la misma práctica en la
 * misma sede. La regla la hace cumplir el unique {@code uk_oferta_practica_sede} de V83, no una
 * lectura previa: con una lectura, las dos verían "no existe" y entrarían las dos.
 *
 * <p>La primera alta queda sin commitear; la segunda se larga y tiene que quedar esperando el
 * índice único. Al commitear la primera, la segunda recibe 409 {@code practica-ya-habilitada-en-sede}
 * y no un 500.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PracticaDeSedeDuplicadaIT {

	@Autowired private OfertaService ofertas;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private TransactionTemplate transacciones;

	@Test
	@DisplayName("dos altas simultáneas de la misma práctica: entra una y la otra recibe 409")
	void dos_altas_simultaneas_de_la_misma_practica_dan_una_y_un_409() throws Exception {
		Fixture fixture = new AgendaFixtures(jdbc).crear(1);
		OperatingActor admin = new OperatingActor(
				fixture.actor().accountId(), false, fixture.organizationId(), fixture.consultorioId());
		long practicaId = jdbc.queryForObject(
				"SELECT id FROM practica WHERE codigo = 'KIN_EVAL' AND organization_id IS NULL", Long.class);
		OfertaAltaCommand alta = new OfertaAltaCommand(
				null, null, null, null, 45, null, null, null, null,
				null, null, null, null, null, null, null, practicaId);

		AtomicReference<Future<Desenlace<OfertaView>>> segunda = new AtomicReference<>();
		try (CarreraDirigida carrera = new CarreraDirigida(jdbc)) {
			OfertaView primera = transacciones.execute(estado -> {
				OfertaView creada = ofertas.crear(admin, fixture.organizationId(), fixture.consultorioId(), alta);
				segunda.set(carrera.largarHastaBloquearse(
						() -> ofertas.crear(admin, fixture.organizationId(), fixture.consultorioId(), alta),
						"oferta_servicio_consultorio"));
				return creada;
			});

			Desenlace<OfertaView> desenlace = CarreraDirigida.resultado(segunda.get());
			assertThat(primera.practicaId()).isEqualTo(practicaId);
			assertThat(desenlace.error()).isInstanceOf(PracticaYaHabilitadaEnSedeException.class);
		}

		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM oferta_servicio_consultorio WHERE consultorio_id = ? AND practica_id = ?",
				Long.class, fixture.consultorioId(), practicaId)).isEqualTo(1L);
	}
}
