package com.akine.organization;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.IaDePlataformaService;
import com.akine.organization.application.PlatformRoleService;
import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las pantallas de IA por HTTP con el AuditTrail real, que exige una transaccion abierta: la ficha de plataforma
 * daba 500 en el despliegue por auditar fuera de una.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {"akine.security.rate-limit.enabled=false", "akine.asistente.clave-cifrado=clave-de-prueba-ia"})
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class IaAuditoriaIT {

	private static final String PASSWORD = "Sintetica-Akine-2026";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired PlatformRoleService roles;
	@Autowired IaDePlataformaService iaDePlataforma;
	@Autowired IaCredencialRepositoryPort credenciales;
	@Autowired PlatformTransactionManager transactionManager;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@Test
	void las_lecturas_de_ia_responden_200_y_la_ficha_de_plataforma_queda_auditada() throws Exception {
		Centro centro = centro("ia-auditoria");
		Centro plataforma = centro("ia-plataforma");
		// El PLATFORM_ADMIN sembrado por las migraciones es la cuenta 1.
		roles.grant(1L, plataforma.cuentaId(), "prueba sintetica");
		String admin = login(plataforma.email());
		jdbc.update("DELETE FROM subscription_adicional WHERE organization_id = ?", centro.organizationId());
		jdbc.update("INSERT INTO subscription_adicional (organization_id, adicional, created_at) VALUES (?, 'IA', now())",
				centro.organizationId());
		String ficha = "/api/v1/platform/organizations/" + centro.organizationId() + "/ia";

		assertThat(leer(ficha, admin).get("nivelIa").asString()).isEqualTo("INTEGRADA");
		assertThat(auditados(centro, "ORGANIZATION_IA_PLATAFORMA_CONSULTADA")).isEqualTo(1);
		leer(ficha + "/historial", admin);
		leer("/api/v1/platform/ia/consumo", admin);
		leer("/api/v1/organizations/" + centro.organizationId() + "/ia/servicio", centro.token());
	}

	@Test
	void al_dejar_la_ia_integrada_despues_del_commit_el_borrado_y_su_auditoria_quedan_guardados() throws Exception {
		Centro centro = centro("ia-baja");
		credenciales.guardar(centro.organizationId(), IaCredencial.Origen.PLATAFORMA,
				"sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY", centro.cuentaId(),
				Instant.now(), null, null);

		new TransactionTemplate(transactionManager).executeWithoutResult(status ->
				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
					@Override
					public void afterCommit() {
						iaDePlataforma.alDejarDeSerIncluida(centro.organizationId());
					}
				}));

		assertThat(credenciales.buscar(centro.organizationId())).isEmpty();
		assertThat(auditados(centro, "ORGANIZATION_IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO")).isEqualTo(1);
	}

	private int auditados(Centro centro, String evento) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE organization_id = ? AND event_type = ?",
				Integer.class, centro.organizationId(), evento);
	}

	private JsonNode leer(String ruta, String token) throws Exception {
		HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri(ruta))
				.header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(r.statusCode()).as(ruta + " " + r.body()).isEqualTo(200);
		return JSON.readTree(r.body());
	}

	record Centro(long cuentaId, String email, long organizationId, String token) {
	}

	private Centro centro(String etiqueta) throws Exception {
		String email = etiqueta + "-" + UUID.randomUUID() + "@ejemplo.test";
		HttpResponse<String> registro = post("/api/v1/auth/register", null, "{\"email\":\"" + email
				+ "\",\"password\":\"" + PASSWORD + "\",\"firstName\":\"Sintetica\",\"lastName\":\"DePrueba\","
				+ "\"organizationName\":\"Centro " + etiqueta + "\"}", "Idempotency-Key", UUID.randomUUID().toString());
		assertThat(registro.statusCode()).as(registro.body()).isEqualTo(202);
		assertThat(jdbc.update("UPDATE cuenta SET estado = 'ACTIVA' WHERE email_normalizado = ?",
				email.toLowerCase(Locale.ROOT))).isEqualTo(1);
		String preContexto = login(email);
		JsonNode primero = leer("/api/v1/me/contexts", preContexto).get(0);
		long organizationId = primero.get("organizationId").asLong();
		Long cuentaId = jdbc.queryForObject("SELECT id FROM cuenta WHERE email_normalizado = ?", Long.class,
				email.toLowerCase(Locale.ROOT));
		return new Centro(cuentaId, email, organizationId,
				seleccionarContexto(preContexto, organizationId, primero.get("consultorioId").asLong()));
	}

	private String login(String email) throws Exception {
		HttpResponse<String> login = post("/api/v1/auth/login", null,
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
		assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
		return JSON.readTree(login.body()).get("accessToken").asString();
	}

	private String seleccionarContexto(String preContexto, long organizationId, long consultorioId) throws Exception {
		HttpResponse<String> contexto = post("/api/v1/auth/context", preContexto,
				"{\"organizationId\":" + organizationId + ",\"consultorioId\":" + consultorioId + "}");
		assertThat(contexto.statusCode()).as(contexto.body()).isEqualTo(200);
		return JSON.readTree(contexto.body()).get("accessToken").asString();
	}

	private HttpResponse<String> post(String ruta, String token, String cuerpo, String... headers) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(ruta))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo));
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		if (headers.length > 0) {
			builder.headers(headers);
		}
		return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String ruta) {
		return URI.create("http://localhost:" + puerto + ruta);
	}
}
