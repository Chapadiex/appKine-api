package com.akine.portal;

import com.akine.identity.domain.TokenDigest;
import com.akine.testsupport.InsertarConId;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que repiten los IT del portal: un centro con su ORG_ADMIN, personas con correo y documento,
 * el portal prendido, y el paciente que acepta su invitacion y entra.
 */
public final class PortalItSoporte {

	public static final String PASSWORD = "Sintetica-Akine-2026";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final int puerto;
	private final JdbcTemplate jdbc;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	public PortalItSoporte(int puerto, JdbcTemplate jdbc) {
		this.puerto = puerto;
		this.jdbc = jdbc;
	}

	public record Usuario(long organizationId, long consultorioId, long cuentaId, String token) {
	}

	public record Respuesta(int status, String body) {
		public JsonNode json() {
			return JSON.readTree(body);
		}

		public String tipo() {
			return json().path("type").asString();
		}
	}

	// =================================================================================
	// Centro, portal y personas
	// =================================================================================

	/** Un centro nuevo con su administrador ya en contexto. */
	public Usuario crearCentro(String etiqueta) {
		String email = registrar(etiqueta);
		long cuentaId = cuentaDe(email);
		jdbc.update("UPDATE membership SET role_code = 'ORG_ADMIN' WHERE account_id = ?", cuentaId);
		return iniciarSesion(email, PASSWORD, null);
	}

	public void prenderPortal(Usuario admin, int maxTurnos, long... ofertas) {
		StringBuilder lista = new StringBuilder();
		for (long o : ofertas) {
			lista.append(lista.isEmpty() ? "" : ",").append(o);
		}
		Respuesta actual = get("/api/v1/organizations/" + admin.organizationId() + "/portal", admin.token());
		Respuesta r = put("/api/v1/organizations/" + admin.organizationId() + "/portal", admin.token(), """
				{"habilitado":true,"invitarAlActivar":true,"anticipacionMinimaHoras":2,
				 "cancelacionHastaHoras":24,"maxTurnosFuturos":%d,"diasHaciaAdelante":30,
				 "ofertasReservables":[%s],"version":%d}""".formatted(maxTurnos, lista,
				actual.json().get("version").asLong()));
		assertThat(r.status()).as(r.body()).isEqualTo(200);
	}

	/** Persona con correo y documento (DNI), sin perfil de paciente. */
	public long crearPersona(Usuario admin, String email, String dni) {
		String sufijo = UUID.randomUUID().toString().substring(0, 12);
		return InsertarConId.insertar(jdbc, """
				INSERT INTO persona (organization_id, tipo_documento, numero_documento, documento_clave,
				                     apellido, nombre, apellido_clave, nombre_clave, email,
				                     active, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'Sintetica', ?, 'SINTETICA', ?, true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", admin.organizationId(), dni == null ? null : "DNI", dni,
				dni == null ? null : dni.replaceAll("[.\\-\\s]", ""),
				"Paciente" + sufijo, ("PACIENTE" + sufijo).toUpperCase(), email);
	}

	/** Activa el perfil de paciente por la API: dispara la invitacion automatica. */
	public Respuesta activarPerfil(Usuario admin, long personaId) {
		return post("/api/v1/personas/" + personaId + "/perfil-paciente", admin.token(), "{}");
	}

	public Respuesta bajaDePerfil(Usuario admin, long personaId) {
		return enviar(constructor("/api/v1/personas/" + personaId + "/perfil-paciente", admin.token())
				.method("DELETE", HttpRequest.BodyPublishers.ofString("{\"motivo\":\"Termino el tratamiento\"}"))
				.build());
	}

	public String estadoDelAcceso(long personaId) {
		return jdbc.queryForObject("SELECT estado FROM portal_acceso WHERE persona_id = ? ORDER BY id DESC LIMIT 1",
				String.class, personaId);
	}

	/**
	 * Le pone a la invitacion pendiente de la persona un token conocido: el real solo viaja en el
	 * correo. Devuelve el token en claro.
	 */
	public String tokenDeLaInvitacion(long personaId) {
		String token = "tok-" + UUID.randomUUID();
		int filas = jdbc.update("""
				UPDATE colaborador_invitacion SET token_hash = ?
				 WHERE id = (SELECT invitacion_id FROM portal_acceso
				              WHERE persona_id = ? AND estado = 'INVITADO')""",
				TokenDigest.of(token), personaId);
		assertThat(filas).as("la persona tiene una invitacion pendiente").isEqualTo(1);
		return token;
	}

	public Respuesta aceptar(String token, String documento) {
		return post("/api/v1/auth/invitations/accept", null, """
				{"token":"%s","nombre":"Ana","apellido":"Sintetica","password":"%s",
				 "aceptaTerminos":true,"versionTerminos":"","numeroDocumento":%s}""".formatted(
				token, PASSWORD, documento == null ? "null" : "\"" + documento + "\""));
	}

	/** Invita (por el alta del perfil), acepta con el documento correcto e inicia sesion. */
	public Usuario pacienteConAcceso(Usuario admin, String etiqueta, String dni) {
		String email = etiqueta + "-" + UUID.randomUUID() + "@ejemplo.test";
		long personaId = crearPersona(admin, email, dni);
		assertThat(activarPerfil(admin, personaId).status()).isEqualTo(200);
		Respuesta aceptada = aceptar(tokenDeLaInvitacion(personaId), dni);
		assertThat(aceptada.status()).as(aceptada.body()).isEqualTo(200);
		return iniciarSesion(email, PASSWORD, admin);
	}

	public long personaDe(Usuario paciente) {
		return jdbc.queryForObject("""
				SELECT persona_id FROM portal_acceso WHERE account_id = ? AND estado = 'ACTIVO'""",
				Long.class, paciente.cuentaId());
	}

	// =================================================================================
	// Cuentas y sesion
	// =================================================================================

	private String registrar(String etiqueta) {
		String email = etiqueta + "-" + UUID.randomUUID() + "@ejemplo.test";
		Respuesta alta = enviar(constructor("/api/v1/auth/register", null)
				.header("Idempotency-Key", UUID.randomUUID().toString())
				.POST(HttpRequest.BodyPublishers.ofString(
						"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\","
								+ "\"firstName\":\"Sintetica\",\"lastName\":\"DePrueba\","
								+ "\"organizationName\":\"Centro " + etiqueta + "\"}"))
				.build());
		assertThat(alta.status()).as("alta self-service: %s", alta.body()).isEqualTo(202);
		jdbc.update("UPDATE cuenta SET estado = 'ACTIVA' WHERE email_normalizado = ?", normalizado(email));
		return email;
	}

	public long cuentaDe(String email) {
		return jdbc.queryForObject("SELECT id FROM cuenta WHERE email_normalizado = ?", Long.class,
				normalizado(email));
	}

	/** Login y contexto: el de la organizacion de {@code en} si viene; si no, el primero. */
	public Usuario iniciarSesion(String email, String password, Usuario en) {
		Respuesta login = post("/api/v1/auth/login", null,
				"{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
		assertThat(login.status()).as("login: %s", login.body()).isEqualTo(200);
		String preContexto = login.json().get("accessToken").asString();

		JsonNode elegido = null;
		for (JsonNode contexto : get("/api/v1/me/contexts", preContexto).json()) {
			if (en == null || contexto.get("organizationId").asLong() == en.organizationId()) {
				elegido = contexto;
				break;
			}
		}
		assertThat(elegido).as("hay un contexto en la organizacion").isNotNull();
		long org = elegido.get("organizationId").asLong();
		long sede = elegido.get("consultorioId").asLong();
		Respuesta sesion = post("/api/v1/auth/context", preContexto,
				"{\"organizationId\":" + org + ",\"consultorioId\":" + sede + "}");
		assertThat(sesion.status()).as("contexto: %s", sesion.body()).isEqualTo(200);
		return new Usuario(org, sede, cuentaDe(email), sesion.json().get("accessToken").asString());
	}

	private static String normalizado(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	// =================================================================================
	// HTTP
	// =================================================================================

	public Respuesta get(String ruta, String token) {
		return enviar(constructor(ruta, token).GET().build());
	}

	public Respuesta put(String ruta, String token, String cuerpo) {
		return enviar(constructor(ruta, token).PUT(HttpRequest.BodyPublishers.ofString(cuerpo)).build());
	}

	public Respuesta post(String ruta, String token, String cuerpo) {
		return enviar(constructor(ruta, token).POST(HttpRequest.BodyPublishers.ofString(cuerpo)).build());
	}

	public Respuesta postIdempotente(String ruta, String token, String cuerpo, String clave) {
		return enviar(constructor(ruta, token).header("Idempotency-Key", clave)
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo)).build());
	}

	private HttpRequest.Builder constructor(String ruta, String token) {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta))
				.header("Content-Type", "application/json");
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return builder;
	}

	private Respuesta enviar(HttpRequest request) {
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			return new Respuesta(response.statusCode(), response.body());
		} catch (IOException e) {
			throw new IllegalStateException("Fallo el request HTTP a " + request.uri(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Request interrumpido a " + request.uri(), e);
		}
	}
}
