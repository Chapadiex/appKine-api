package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.ClaveDeWorkspace;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException.Motivo;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El cliente de la Admin API contra un servidor HTTP local que lo simula: nunca se llama a Anthropic. La clave de
 * administracion es sintetica.
 */
class AdminDeAnthropicHttpTest {

	private static final String ADMIN_KEY = "sk-ant-admin01-sinteticaSoloParaTests";

	private HttpServer servidor;
	private final List<String> pedidos = new CopyOnWriteArrayList<>();
	private volatile int status = 200;
	private volatile String respuesta = "{}";

	@BeforeEach
	void arrancar() throws IOException {
		servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/", exchange -> {
			String cuerpo = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			pedidos.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " key="
					+ exchange.getRequestHeaders().getFirst("x-api-key") + " v="
					+ exchange.getRequestHeaders().getFirst("anthropic-version") + " beta="
					+ exchange.getRequestHeaders().getFirst("anthropic-beta") + " body=" + cuerpo);
			byte[] bytes = respuesta.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("content-type", "application/json");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		servidor.start();
	}

	@AfterEach
	void parar() {
		servidor.stop(0);
	}

	private AdminDeAnthropicHttp cliente(String clave) {
		return new AdminDeAnthropicHttp("http://127.0.0.1:" + servidor.getAddress().getPort(), clave,
				Duration.ofSeconds(3));
	}

	@Test
	void sin_clave_de_administracion_dice_que_no_esta_configurada_y_no_llama_a_nadie() {
		AdminDeAnthropicHttp admin = cliente("");

		assertThat(admin.configurada()).isFalse();
		assertThatThrownBy(() -> admin.crearWorkspace("akine-centro-1-x"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.NO_CONFIGURADA));
		assertThat(pedidos).isEmpty();
	}

	@Test
	void crea_el_workspace_con_la_clave_de_administracion_en_el_header() {
		respuesta = "{\"id\":\"wrkspc_01ABC\",\"name\":\"akine-centro-7-norte\",\"type\":\"workspace\"}";

		var workspace = cliente(ADMIN_KEY).crearWorkspace("akine-centro-7-norte");

		assertThat(workspace.id()).isEqualTo("wrkspc_01ABC");
		assertThat(workspace.nombre()).isEqualTo("akine-centro-7-norte");
		assertThat(pedidos).singleElement().satisfies(p -> {
			assertThat(p).startsWith("POST /v1/organizations/workspaces key=" + ADMIN_KEY + " v=2023-06-01");
			assertThat(p).contains("\"name\":\"akine-centro-7-norte\"");
		});
	}

	@Test
	void lista_las_claves_del_workspace_con_su_pista_parcial() {
		respuesta = """
				{"data":[{"id":"apikey_01A","name":"asistente","partial_key_hint":"sk-ant-api03-R2D...igAA","status":"active"},
				         {"id":"apikey_01B","name":"otra","partial_key_hint":"sk-ant-api03-Zzz...wxyz","status":"active"}],
				 "has_more":false,"last_id":"apikey_01B"}""";

		List<ClaveDeWorkspace> claves = cliente(ADMIN_KEY).listarClaves("wrkspc_01ABC");

		assertThat(claves).extracting(ClaveDeWorkspace::id).containsExactly("apikey_01A", "apikey_01B");
		assertThat(claves.get(0).pista()).isEqualTo("sk-ant-api03-R2D...igAA");
		assertThat(pedidos).singleElement().asString().contains("workspace_id=wrkspc_01ABC").contains("status=active");
	}

	@Test
	void archiva_una_clave_con_status_archived() {
		respuesta = "{\"id\":\"apikey_01A\",\"status\":\"archived\"}";

		cliente(ADMIN_KEY).archivarClave("apikey_01A");

		assertThat(pedidos).singleElement().asString()
				.startsWith("POST /v1/organizations/api_keys/apikey_01A")
				.contains("\"status\":\"archived\"");
	}

	@Test
	void los_errores_de_anthropic_son_tipados_y_no_incluyen_la_clave() {
		status = 401;
		assertThatThrownBy(() -> cliente(ADMIN_KEY).archivarClave("x"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class, e -> {
					assertThat(e.getMotivo()).isEqualTo(Motivo.RECHAZADA);
					assertThat(e.getMessage()).doesNotContain(ADMIN_KEY);
				});
		status = 404;
		assertThatThrownBy(() -> cliente(ADMIN_KEY).archivarClave("x"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.NO_ENCONTRADO));
		status = 400;
		assertThatThrownBy(() -> cliente(ADMIN_KEY).crearWorkspace("repetido"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.PEDIDO_INVALIDO));
		status = 529;
		assertThatThrownBy(() -> cliente(ADMIN_KEY).crearWorkspace("x"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.SIN_RESPUESTA));
		status = 429;
		assertThatThrownBy(() -> cliente(ADMIN_KEY).crearWorkspace("x"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.SIN_RESPUESTA));
		// Sin reintentos: un pedido por llamada.
		assertThat(pedidos).hasSize(5);
	}

	@Test
	void sin_servidor_es_sin_respuesta_y_el_toString_no_muestra_la_clave() {
		servidor.stop(0);

		AdminDeAnthropicHttp admin = cliente(ADMIN_KEY);
		assertThatThrownBy(() -> admin.listarClaves("w"))
				.isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.SIN_RESPUESTA));
		assertThat(admin.toString()).doesNotContain(ADMIN_KEY);
	}

	@Test
	void el_costo_oficial_se_pide_con_el_beta_agrupado_por_workspace_y_se_pagina() {
		respuesta = """
				{"data":[{"starting_at":"2026-12-01T00:00:00Z","ending_at":"2026-12-02T00:00:00Z",
				  "results":[{"workspace_id":"wrkspc_a","cost_usd":"1.2500"},{"workspace_id":"wrkspc_b","amount":"250"},
				             {"workspace_id":null,"cost_usd":"9"}]}],
				 "has_more":false,"next_page":null}""";

		var costos = cliente(ADMIN_KEY).costoPorWorkspace(java.time.LocalDate.of(2026, 11, 7),
				java.time.LocalDate.of(2026, 12, 8));

		assertThat(costos).hasSize(2);
		assertThat(costos.get(0).workspaceId()).isEqualTo("wrkspc_a");
		assertThat(costos.get(0).dia()).isEqualTo(java.time.LocalDate.of(2026, 12, 1));
		assertThat(costos.get(0).costoUsd()).isEqualByComparingTo("1.25");
		assertThat(costos.get(1).costoUsd()).as("amount en centavos").isEqualByComparingTo("2.50");
		assertThat(pedidos).singleElement().satisfies(p -> assertThat(p)
				.contains("GET /v1/organizations/analytics/cost?")
				.contains("group_by%5B%5D=workspace_id").contains("bucket_width=1d")
				.contains("starting_at=2026-11-07T00:00:00Z").contains("ending_at=2026-12-08T00:00:00Z")
				.contains("beta=analytics-usage-cost-2026-08-24").contains("key=" + ADMIN_KEY));
	}

	@Test
	void el_costo_oficial_sin_clave_de_administracion_no_llama_a_nadie() {
		assertThatThrownBy(() -> cliente("").costoPorWorkspace(java.time.LocalDate.of(2026, 12, 1),
				java.time.LocalDate.of(2026, 12, 2))).isInstanceOfSatisfying(AdminDeAnthropicException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.NO_CONFIGURADA));
		assertThat(pedidos).isEmpty();
	}
}
