package com.akine.contracting;

import com.akine.TestcontainersConfiguration;
import com.akine.contracting.ConvenioFixtures.Desenlace;
import com.akine.contracting.ConvenioFixtures.Escenario;
import com.akine.contracting.application.ConvenioService;
import com.akine.contracting.application.ConvenioView;
import com.akine.contracting.application.OperatingActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.concurrent.Callable;

import static com.akine.contracting.ConvenioFixtures.enParalelo;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El convenio del plan (V43): uno solo por plan, sin sede. Desde V83 lleva requisitos y tope; lo
 * que paga la obra social lo dicen el arancel de la practica y las reglas.
 *
 * <p>Contra la base real porque lo que decide son la consulta con {@code consultorio_id IS NULL},
 * el orden que pone primero al de la sede, el unique parcial {@code uk_convenio_del_plan_activo} y
 * el {@code FOR UPDATE} sobre la fila del plan.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class ConvenioDelPlanIT {

	@Autowired private ConvenioService convenioService;
	@Autowired private JdbcTemplate jdbc;

	private ConvenioFixtures fixtures;

	@BeforeEach
	void prepararFixtures() {
		fixtures = new ConvenioFixtures(jdbc);
	}

	@Test
	@DisplayName("dos altas simultaneas del convenio del plan dejan uno solo y devuelven el mismo")
	void asegurar_es_idempotente_con_concurrencia() {
		Escenario escenario = fixtures.crear();
		OperatingActor actor = actor(escenario);

		Callable<ConvenioView> asegurar = () -> convenioService.asegurarDelPlan(
				actor, escenario.financiadorId(), escenario.planId());
		List<Desenlace<ConvenioView>> desenlaces = enParalelo(List.of(asegurar, asegurar, asegurar));

		assertThat(desenlaces).as("ninguna falla: %s", desenlaces).noneMatch(Desenlace::fallo);
		assertThat(desenlaces.stream().map(d -> d.valor().id()).distinct().count())
				.as("las tres devuelven el mismo convenio").isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM convenio
				 WHERE organization_id = ? AND plan_id = ? AND consultorio_id IS NULL AND active
				""", Long.class, escenario.organizationId(), escenario.planId()))
				.isEqualTo(1);
		assertThat(desenlaces.get(0).valor().consultorioId()).isNull();
	}

	private static OperatingActor actor(Escenario escenario) {
		return new OperatingActor(
				escenario.accountId(), false, escenario.organizationId(), escenario.consultorioId());
	}

}
