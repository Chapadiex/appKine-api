package com.akine.organization;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.IaConsumoService;
import com.akine.organization.application.SincronizacionDeCostoOficial;
import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.domain.port.IaCupoRepositoryPort;
import com.akine.organization.domain.port.IaTareaLockPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import com.akine.organization.spi.IaCupoAgotadoException;
import com.akine.organization.spi.IaDelCentro;
import com.akine.platform.spi.modelo.ObservadorDeConsumoDeIa;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El consumo y el cupo de IA contra PostgreSQL: la suma concurrente sin perder consultas, el costo por modelo, el
 * corte del cupo en el punto unico (IaDelCentro.resolver), el historial, la sincronizacion oficial con Admin API
 * simulada y el lease de la tarea.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
		properties = "akine.asistente.clave-cifrado=clave-de-prueba-ia")
@ActiveProfiles("local")
@Import({TestcontainersConfiguration.class, IaConsumoPersistenciaIT.AdminSimulada.class})
class IaConsumoPersistenciaIT {

	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";

	/** La Admin API simulada: configurada y con un costo fijo; nunca sale a la red. */
	@TestConfiguration
	static class AdminSimulada {
		@Bean
		@Primary
		com.akine.platform.spi.modelo.agente.AdminDeAnthropic adminSimulada() {
			var admin = org.mockito.Mockito.mock(com.akine.platform.spi.modelo.agente.AdminDeAnthropic.class);
			org.mockito.Mockito.when(admin.configurada()).thenReturn(true);
			org.mockito.Mockito.when(admin.costoPorWorkspace(org.mockito.ArgumentMatchers.any(),
					org.mockito.ArgumentMatchers.any())).thenAnswer(i -> costosSimulados);
			return admin;
		}
	}

	static volatile List<com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace> costosSimulados = List.of();

	@Autowired JdbcTemplate jdbc;
	@Autowired ObservadorDeConsumoDeIa observador;
	@Autowired IaConsumoService servicio;
	@Autowired IaCupoRepositoryPort cupos;
	@Autowired IaDelCentro ia;
	@Autowired IaCredencialRepositoryPort credenciales;
	@Autowired IaWorkspaceRepositoryPort workspaces;
	@Autowired IaTareaLockPort lock;
	@Autowired SincronizacionDeCostoOficial sincronizacion;

	private long organizacion(String s) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				"Centro " + s, "ia-consumo-it-" + s);
	}

	private String sufijo() {
		return UUID.randomUUID().toString().substring(0, 8);
	}

	private void contratar(long org, String adicional) {
		jdbc.update("""
				INSERT INTO subscription (organization_id, plan_id, status, started_at, active, version, created_at,
				                          updated_at, contratacion_definida)
				SELECT ?, id, 'ACTIVA', CURRENT_TIMESTAMP, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, true
				FROM plan WHERE code = 'BASE'""", org);
		jdbc.update("INSERT INTO subscription_adicional (organization_id, adicional, created_at) VALUES (?, ?, now())", org, adicional);
	}

	@Test
	void cuarenta_consultas_simultaneas_se_suman_todas_sin_perder_ninguna() throws Exception {
		long org = organizacion(sufijo());
		int hilos = 8, porHilo = 5;
		ExecutorService pool = Executors.newFixedThreadPool(hilos);
		CountDownLatch salida = new CountDownLatch(1);
		for (int h = 0; h < hilos; h++) {
			pool.submit(() -> {
				salida.await();
				for (int i = 0; i < porHilo; i++) {
					observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-haiku-5-5", 1_000_000, 0, 0, 0);
				}
				return null;
			});
		}
		salida.countDown();
		pool.shutdown();
		assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

		var fila = jdbc.queryForMap("SELECT consultas, tokens_entrada, costo_estimado_usd FROM ia_consumo_diario "
				+ "WHERE organization_id = ?", org);
		assertThat(((Number) fila.get("consultas")).longValue()).isEqualTo(40);
		assertThat(((Number) fila.get("tokens_entrada")).longValue()).isEqualTo(40_000_000L);
		assertThat((BigDecimal) fila.get("costo_estimado_usd")).isEqualByComparingTo("4.00"); // 40 x 0,10
	}

	@Test
	void una_pregunta_a_la_biblioteca_cuenta_una_consulta_y_suma_el_costo_de_sus_dos_llamadas() {
		long org = organizacion(sufijo());
		var biblioteca = com.akine.platform.spi.modelo.FuncionDeIa.BIBLIOTECA;
		observador.registrarPasoPrevio(org, biblioteca, "claude-haiku-5-5", 1_000_000, 0, 0, 0); // interpretacion
		observador.registrar(org, biblioteca, "claude-haiku-5-5", 1_000_000, 0, 0, 0); // generacion

		var fila = jdbc.queryForMap("SELECT consultas, tokens_entrada, costo_estimado_usd FROM ia_consumo_diario "
				+ "WHERE organization_id = ?", org);
		assertThat(((Number) fila.get("consultas")).longValue()).isEqualTo(1);
		assertThat(((Number) fila.get("tokens_entrada")).longValue()).isEqualTo(2_000_000L);
		assertThat((BigDecimal) fila.get("costo_estimado_usd")).isEqualByComparingTo("0.20");
	}

	@Test
	void un_modelo_sin_precio_guarda_costo_nulo_y_no_pisa_lo_acumulado_de_otro() {
		long org = organizacion(sufijo());
		observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.DICTADO, "modelo-sin-precio", 100, 50, 0, 0);
		observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.DICTADO, "claude-sonnet-5-5", 1_000_000, 0, 0, 0);

		assertThat(jdbc.queryForObject("SELECT costo_estimado_usd FROM ia_consumo_diario WHERE organization_id = ? "
				+ "AND modelo = 'modelo-sin-precio'", BigDecimal.class, org)).isNull();
		assertThat(jdbc.queryForObject("SELECT costo_estimado_usd FROM ia_consumo_diario WHERE organization_id = ? "
				+ "AND modelo = 'claude-sonnet-5-5'", BigDecimal.class, org)).isEqualByComparingTo("2.00");
	}

	@Test
	void con_ia_incluida_el_resolver_corta_al_llegar_al_cupo_y_subir_el_cupo_lo_reabre() {
		long org = organizacion(sufijo());
		contratar(org, "IA");
		credenciales.guardar(org, IaCredencial.Origen.PLATAFORMA, CLAVE, null, Instant.now(), null, null);
		cupos.fijar(org, new BigDecimal("5.00"), Instant.now().minusSeconds(60), null, Instant.now());

		observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 2_000_000, 0, 0, 0); // 4 USD de 5
		assertThat(ia.resolver(org).utilizable()).isTrue();
		assertThat(servicio.mesEnCurso(org, com.akine.organization.spi.NivelIa.INTEGRADA).superoAviso()).isTrue();

		observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 500_000, 0, 0, 0); // 5 USD: tope
		assertThatThrownBy(() -> ia.resolver(org)).isInstanceOf(IaCupoAgotadoException.class);

		cupos.fijar(org, new BigDecimal("10.00"), Instant.now(), null, Instant.now());
		assertThat(ia.resolver(org).utilizable()).isTrue();
		assertThat(cupos.historia(org)).hasSize(2);
	}

	@Test
	void con_cuenta_propia_el_resolver_nunca_corta_y_el_consumo_se_registra_para_el_centro() {
		long org = organizacion(sufijo());
		contratar(org, "IA_PROPIA");
		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(), null, null);

		observador.registrar(org, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 100_000_000, 0, 0, 0); // 200 USD

		assertThat(ia.resolver(org).utilizable()).isTrue();
		var c = servicio.mesEnCurso(org, com.akine.organization.spi.NivelIa.PROPIA);
		assertThat(c.costoEstimadoUsd()).isEqualByComparingTo("200");
		assertThat(c.cupoUsd()).isNull();
		assertThatThrownBy(() -> servicio.historial(org, 0, 12))
				.isInstanceOf(com.akine.organization.domain.exception.IaNoIncluidaException.class);
	}

	@Test
	void la_sincronizacion_guarda_el_costo_oficial_por_centro_y_dia_y_lo_reemplaza() {
		long org = organizacion(sufijo());
		String ws = "wrkspc_it_" + sufijo();
		workspaces.guardar(org, ws, "akine-centro-it", null, Instant.now());
		LocalDate hoy = LocalDate.now(ZoneOffset.UTC);
		costosSimulados = List.of(
				new com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace(ws, hoy, new BigDecimal("1.10")),
				new com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace(ws, hoy.minusDays(1), new BigDecimal("2.20")),
				new com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace("wrkspc_otro", hoy, new BigDecimal("99")));

		assertThat(sincronizacion.sincronizar()).isGreaterThanOrEqualTo(2);
		costosSimulados = List.of(
				new com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace(ws, hoy, new BigDecimal("1.50")));
		sincronizacion.sincronizar();

		assertThat(jdbc.queryForObject("SELECT costo_usd FROM ia_costo_oficial_diario WHERE organization_id = ? AND dia = ?",
				BigDecimal.class, org, java.sql.Date.valueOf(hoy))).isEqualByComparingTo("1.50");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ia_costo_oficial_diario WHERE organization_id = ?",
				Integer.class, org)).isEqualTo(2);
	}

	@Test
	void el_lease_lo_tiene_un_solo_nodo_a_la_vez_y_se_toma_de_nuevo_al_soltarlo_o_vencer() {
		String tarea = "it-" + sufijo();
		Instant t0 = Instant.parse("2026-12-07T10:00:00Z");

		assertThat(lock.tomar(tarea, "nodo-a", t0, Duration.ofMinutes(10))).isTrue();
		assertThat(lock.tomar(tarea, "nodo-b", t0.plusSeconds(60), Duration.ofMinutes(10))).isFalse();
		assertThat(lock.tomar(tarea, "nodo-a", t0.plusSeconds(60), Duration.ofMinutes(10))).as("el mismo nodo renueva").isTrue();
		lock.soltar(tarea, "nodo-b"); // ajeno: no suelta
		assertThat(lock.tomar(tarea, "nodo-b", t0.plusSeconds(120), Duration.ofMinutes(10))).isFalse();
		lock.soltar(tarea, "nodo-a");
		assertThat(lock.tomar(tarea, "nodo-b", t0.plusSeconds(120), Duration.ofMinutes(10))).isTrue();
		assertThat(lock.tomar(tarea, "nodo-a", t0.plus(Duration.ofHours(1)), Duration.ofMinutes(10))).as("vencido").isTrue();
	}
}
