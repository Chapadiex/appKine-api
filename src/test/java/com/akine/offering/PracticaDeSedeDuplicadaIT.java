package com.akine.offering;

import com.akine.TestcontainersConfiguration;
import com.akine.offering.application.OfertaAltaCommand;
import com.akine.offering.application.OfertaService;
import com.akine.offering.application.OfertaView;
import com.akine.offering.application.OperatingActor;
import com.akine.offering.domain.exception.OfertaNombreComercialTakenException;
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

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Review Focus 5 del plan "turno por práctica": dos altas simultáneas de la misma práctica en el
 * mismo centro. La regla la hace cumplir el unique parcial {@code uk_oferta_practica_centro} de V86, no una
 * lectura previa: con una lectura, las dos verían "no existe" y entrarían las dos.
 *
 * <p>Las dos altas salen juntas. Cualquiera sea el orden, entra una y la otra recibe 409
 * ({@code practica-ya-habilitada-en-sede}, o el del nombre comercial si Postgres choca primero
 * con ese unique: la práctica pone el nombre por defecto), nunca un 500.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PracticaDeSedeDuplicadaIT {

	@Autowired private OfertaService ofertas;
	@Autowired private JdbcTemplate jdbc;

	@Test
	@DisplayName("dos altas simultáneas de la misma práctica: entra una y la otra recibe 409")
	void dos_altas_simultaneas_de_la_misma_practica_dan_una_y_un_409() throws Exception {
		Fixture fixture = new AgendaFixtures(jdbc).crear(1);
		OperatingActor admin = new OperatingActor(
				fixture.actor().accountId(), false, fixture.organizationId(), fixture.consultorioId());
		// V86: la práctica del centro la gestiona un ORG_ADMIN de toda la organización.
		jdbc.update("UPDATE membership SET consultorio_id = NULL WHERE account_id = ? AND consultorio_id = ?",
				fixture.actor().accountId(), fixture.consultorioId());
		long practicaId = jdbc.queryForObject(
				"SELECT id FROM practica WHERE codigo = 'KIN_EVAL' AND organization_id IS NULL", Long.class);
		OfertaAltaCommand alta = new OfertaAltaCommand(
				null, null, null, null, 45, null, null, null, null,
				null, null, null, null, null, null, null, practicaId);

		CountDownLatch largada = new CountDownLatch(1);
		Callable<Object> alta1 = () -> {
			largada.await();
			try {
				return ofertas.crear(admin, fixture.organizationId(), fixture.consultorioId(), alta);
			} catch (RuntimeException rechazo) {
				return rechazo;
			}
		};
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		List<Object> desenlaces;
		try {
			List<Future<Object>> futuros = List.of(hilos.submit(alta1), hilos.submit(alta1));
			largada.countDown();
			desenlaces = List.of(futuros.get(0).get(60, TimeUnit.SECONDS), futuros.get(1).get(60, TimeUnit.SECONDS));
		} finally {
			hilos.shutdownNow();
		}

		assertThat(desenlaces).as("desenlaces: %s", desenlaces).hasSize(2);
		assertThat(desenlaces).filteredOn(OfertaView.class::isInstance).hasSize(1);
		assertThat(desenlaces).filteredOn(d -> d instanceof PracticaYaHabilitadaEnSedeException
				|| d instanceof OfertaNombreComercialTakenException).hasSize(1);

		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM oferta_servicio_consultorio WHERE organization_id = ? AND practica_id = ? "
				+ "AND consultorio_id IS NULL AND deleted_at IS NULL",
				Long.class, fixture.organizationId(), practicaId)).isEqualTo(1L);
	}
}
