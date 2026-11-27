package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.PreferenciaCreada;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pagar la suscripcion con Mercado Pago de punta a punta (27/11/2026, spec §6.1 y §7): HTTP real,
 * la cadena de seguridad y el filtro de tenant, PostgreSQL, y la pasarela reemplazada por una falsa.
 */
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"akine.security.rate-limit.enabled=false",
				"akine.pago.mercadopago.enabled=true",
				"akine.pago.mercadopago.access-token=TEST-token-sintetico",
				"akine.pago.mercadopago.notification-url=https://akine.test/api/v1/public/mercadopago/notificaciones",
				"akine.pago.mercadopago.public-web-url=https://akine.test"})
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PagoIT {

	private static final String PASSWORD = "Sintetica-Akine-2026";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String INIT_POINT = "https://mercadopago.test/checkout?pref=";

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired PasarelaFalsa pasarela;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	@TestConfiguration
	static class ConPasarelaFalsa {

		@Bean
		@Primary
		PasarelaFalsa pasarelaFalsa() {
			return new PasarelaFalsa();
		}
	}

	/** Anota lo que se le pidio y responde una preferencia sintetica. */
	static class PasarelaFalsa implements PasarelaDePago {

		final List<SolicitudDePreferencia> pedidas = new CopyOnWriteArrayList<>();

		@Override
		public PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud) {
			pedidas.add(solicitud);
			String id = "pref-" + solicitud.referencia();
			return new PreferenciaCreada(id, INIT_POINT + id);
		}

		@Override
		public Optional<PagoInformado> consultarPago(String pagoId) {
			return Optional.empty();
		}

		@Override
		public Optional<PagoInformado> buscarPorReferencia(UUID referencia) {
			return Optional.empty();
		}
	}

	@BeforeEach
	void limpiar() {
		pasarela.pedidas.clear();
	}

	@Test
	void crearCongelaLaCotizacionYDevuelveInitPoint() {
		Sesion s = altaCompleta("pago-crear");
		cargarPrecios(s.organizationId());

		Respuesta cotizacion = get(rutaSuscripcion(s) + "/cotizacion?meses=3", s.token());
		assertThat(cotizacion.status()).as(cotizacion.body()).isEqualTo(200);
		BigDecimal cotizado = cotizacion.json().get("total").decimalValue();

		String clave = UUID.randomUUID().toString();
		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":3}", clave);
		assertThat(creado.status()).as(creado.body()).isEqualTo(201);
		String intentoId = creado.json().get("intentoId").asString();
		assertThat(creado.json().get("initPoint").asString()).isEqualTo(INIT_POINT + "pref-" + intentoId);

		Map<String, Object> fila = jdbc.queryForMap(
				"SELECT total, estado, preferencia_id, meses FROM intento_de_pago WHERE referencia = ?::uuid",
				intentoId);
		assertThat((BigDecimal) fila.get("total")).isEqualByComparingTo(cotizado);
		assertThat(fila.get("estado")).isEqualTo("CREADO");
		assertThat(fila.get("preferencia_id")).isEqualTo("pref-" + intentoId);

		assertThat(pasarela.pedidas).singleElement().satisfies(pedida -> {
			assertThat(pedida.referencia()).hasToString(intentoId);
			assertThat(pedida.total()).isEqualByComparingTo(cotizado);
			assertThat(pedida.moneda()).isEqualTo("ARS");
			assertThat(pedida.titulo()).startsWith("AKINE — ").endsWith(" — 3 meses");
			assertThat(pedida.emailDelPagador()).isEqualToIgnoringCase(s.email());
		});

		Respuesta repetido = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":3}", clave);
		assertThat(repetido.status()).as(repetido.body()).isEqualTo(201);
		assertThat(repetido.json().get("intentoId").asString()).as("misma clave, mismo intento").isEqualTo(intentoId);
		assertThat(pasarela.pedidas).as("el reintento no crea otra preferencia").hasSize(1);

		Respuesta visto = get(rutaSuscripcion(s) + "/pagos/" + intentoId, s.token());
		assertThat(visto.status()).as(visto.body()).isEqualTo(200);
		assertThat(visto.texto("estado")).isEqualTo("CREADO");
		assertThat(visto.json().get("total").decimalValue()).isEqualByComparingTo(cotizado);
	}

	@Test
	void suspendidaManual_409PagoNoAdmitido() {
		Sesion s = altaCompleta("pago-suspendida");
		cargarPrecios(s.organizationId());
		jdbc.update("UPDATE subscription SET status = 'SUSPENDIDA', prueba_hasta = NULL WHERE organization_id = ?",
				s.organizationId());

		Respuesta respuesta = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":1}",
				UUID.randomUUID().toString());

		assertThat(respuesta.status()).as(respuesta.body()).isEqualTo(409);
		assertThat(respuesta.texto("type")).endsWith("pago-no-admitido");
		assertThat(intentosDe(s.organizationId())).isZero();
		assertThat(pasarela.pedidas).isEmpty();
	}

	@Test
	void sinPrecios_409PrecioNoDefinido() {
		Sesion s = altaCompleta("pago-sin-precio");
		cargarPrecios(s.organizationId());
		// Un plan retirado (inactivo, no ofrecido) propio del test: ninguna tanda de precios lo incluye.
		Long planRetirado = jdbc.queryForObject("""
				INSERT INTO plan (code, name, active, ofrecido, version, created_at, updated_at)
				VALUES (?, 'Plan retirado sintetico', false, false, 0, now(), now()) RETURNING id""",
				Long.class, "RET-" + UUID.randomUUID().toString().substring(0, 8));
		jdbc.update("UPDATE subscription SET plan_id = ? WHERE organization_id = ?", planRetirado, s.organizationId());

		Respuesta respuesta = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":1}",
				UUID.randomUUID().toString());

		assertThat(respuesta.status()).as(respuesta.body()).isEqualTo(409);
		assertThat(respuesta.texto("type")).endsWith("precio-no-definido");
		assertThat(intentosDe(s.organizationId())).isZero();
	}

	@Test
	void sinAccesoPuedePagarYNadaMas() {
		Sesion s = altaCompleta("pago-sin-acceso");
		cargarPrecios(s.organizationId());
		// Pagada hace mas de 18 dias: SIN_ACCESO. El token se emitio antes, con el centro abierto.
		cerrarPorFaltaDePago(s.organizationId());

		assertThat(get(rutaSuscripcion(s) + "/cotizacion?meses=1", s.token()).status()).isEqualTo(200);
		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":1}",
				UUID.randomUUID().toString());
		assertThat(creado.status()).as(creado.body()).isEqualTo(201);
		String intentoId = creado.json().get("intentoId").asString();
		assertThat(get(rutaSuscripcion(s) + "/pagos/" + intentoId, s.token()).status()).isEqualTo(200);
		assertThat(get(rutaSuscripcion(s) + "/pagos", s.token()).status()).isEqualTo(200);

		String org = "/api/v1/organizations/" + s.organizationId();
		assertThat(get(org + "/consultorios", s.token()).status()).as("el resto del contexto sigue cerrado")
				.isEqualTo(404);
		assertThat(get(rutaSuscripcion(s), s.token()).status()).as("incluso el resto de /subscription")
				.isEqualTo(404);
	}

	@Test
	void sinAcceso_adminSeleccionaContextoYSoloPuedePagar() {
		Sesion s = altaCompleta("pago-selecciona");
		cargarPrecios(s.organizationId());
		cerrarPorFaltaDePago(s.organizationId());

		String preContexto = login(s.email());
		JsonNode contextos = get("/api/v1/me/contexts", preContexto).json();
		assertThat(contextos).anySatisfy(c -> {
			assertThat(c.get("organizationId").asLong()).isEqualTo(s.organizationId());
			assertThat(c.get("sinAcceso").asBoolean()).as("el selector lo marca sin acceso").isTrue();
		});
		Respuesta seleccion = seleccionar(preContexto, s.organizationId(), s.consultorioId());
		assertThat(seleccion.status()).as(seleccion.body()).isEqualTo(200);
		String token = seleccion.texto("accessToken");

		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", token, "{\"meses\":1}", UUID.randomUUID().toString());
		assertThat(creado.status()).as(creado.body()).isEqualTo(201);
		assertThat(get("/api/v1/organizations/" + s.organizationId() + "/consultorios", token).status())
				.as("con el contexto de solo pago, el resto sigue cerrado").isEqualTo(404);
	}

	@Test
	void sinAcceso_sinTenantUpdateNoSelecciona() {
		Sesion centro = altaCompleta("pago-centro");
		Sesion otra = altaCompleta("pago-administrativo");
		long cuenta = jdbc.queryForObject("SELECT id FROM cuenta WHERE email_normalizado = ?", Long.class,
				otra.email().toLowerCase(Locale.ROOT));
		jdbc.update("""
				INSERT INTO membership (organization_id, account_id, role_code, valid_from, created_at, updated_at)
				VALUES (?, ?, 'ADMINISTRATIVO', now() - interval '1 day', now(), now())""",
				centro.organizationId(), cuenta);
		assertThat(seleccionar(login(otra.email()), centro.organizationId(), centro.consultorioId()).status())
				.as("con el centro abierto la membership alcanza").isEqualTo(200);
		cerrarPorFaltaDePago(centro.organizationId());

		Respuesta seleccion = seleccionar(login(otra.email()), centro.organizationId(), centro.consultorioId());

		assertThat(seleccion.status()).as(seleccion.body()).isEqualTo(404);
	}

	// ------------------------------------------------------------------ apoyo

	private static String rutaSuscripcion(Sesion s) {
		return "/api/v1/organizations/" + s.organizationId() + "/subscription";
	}

	private int intentosDe(long organizationId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM intento_de_pago WHERE organization_id = ?",
				Integer.class, organizationId);
	}

	/** Precios vigentes para el plan del centro, el segundo servicio y la IA, mas un escalon de 3 meses. */
	private void cargarPrecios(long organizationId) {
		String plan = jdbc.queryForObject("""
				SELECT p.code FROM subscription s JOIN plan p ON p.id = s.plan_id WHERE s.organization_id = ?""",
				String.class, organizationId);
		jdbc.update("""
				INSERT INTO precio (concepto, codigo, monto_mensual, vigente_desde, cargado_por) VALUES
				  ('PLAN', ?, 30000.00, clock_timestamp() - interval '1 day', 1),
				  ('SEGUNDO_SERVICIO', NULL, 12000.00, clock_timestamp() - interval '1 day', 1),
				  ('ADICIONAL', 'IA', 8000.00, clock_timestamp() - interval '1 day', 1)""", plan);
		jdbc.update("""
				INSERT INTO descuento_por_meses (meses_desde, porcentaje, vigente_desde, cargado_por)
				VALUES (3, 10.00, clock_timestamp() - interval '1 day', 1)""");
	}

	private record Sesion(long organizationId, long consultorioId, String email, String token) {
	}

	private record Respuesta(int status, String body) {

		JsonNode json() {
			return JSON.readTree(body);
		}

		String texto(String campo) {
			JsonNode valor = json().get(campo);
			return valor == null || valor.isNull() ? null : valor.asString();
		}
	}

	/** Alta self-service, activacion, login y seleccion de contexto, por el camino real. */
	private Sesion altaCompleta(String etiqueta) {
		String email = etiqueta + "-" + UUID.randomUUID() + "@ejemplo.test";
		Respuesta alta = post("/api/v1/auth/register", null, """
				{"email":"%s","password":"%s","firstName":"Sintetica","lastName":"DePrueba",\
				"organizationName":"Centro %s"}""".formatted(email, PASSWORD, etiqueta), UUID.randomUUID().toString());
		assertThat(alta.status()).as(alta.body()).isEqualTo(202);
		assertThat(jdbc.update("UPDATE cuenta SET estado = 'ACTIVA' WHERE email_normalizado = ?",
				email.toLowerCase(Locale.ROOT))).isEqualTo(1);

		String preContexto = login(email);
		JsonNode contexto = get("/api/v1/me/contexts", preContexto).json().get(0);
		long organizationId = contexto.get("organizationId").asLong();
		long consultorioId = contexto.get("consultorioId").asLong();
		Respuesta seleccion = seleccionar(preContexto, organizationId, consultorioId);
		assertThat(seleccion.status()).as(seleccion.body()).isEqualTo(200);
		return new Sesion(organizationId, consultorioId, email, seleccion.texto("accessToken"));
	}

	private String login(String email) {
		Respuesta login = post("/api/v1/auth/login", null,
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}", null);
		assertThat(login.status()).as(login.body()).isEqualTo(200);
		return login.texto("accessToken");
	}

	private Respuesta seleccionar(String preContexto, long organizationId, long consultorioId) {
		return post("/api/v1/auth/context", preContexto,
				"{\"organizationId\":" + organizationId + ",\"consultorioId\":" + consultorioId + "}", null);
	}

	private void cerrarPorFaltaDePago(long organizationId) {
		jdbc.update("""
				UPDATE subscription SET status = 'ACTIVA', prueba_hasta = NULL,
				       pagado_hasta = now() - interval '19 days'
				 WHERE organization_id = ?""", organizationId);
	}

	private Respuesta get(String ruta, String token) {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(ruta)).GET();
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return ejecutar(builder.build());
	}

	private Respuesta post(String ruta, String token, String cuerpo, String idempotencyKey) {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(ruta))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo));
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		if (idempotencyKey != null) {
			builder.header("Idempotency-Key", idempotencyKey);
		}
		return ejecutar(builder.build());
	}

	private URI uri(String ruta) {
		return URI.create("http://localhost:" + puerto + ruta);
	}

	private Respuesta ejecutar(HttpRequest request) {
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			return new Respuesta(response.statusCode(), response.body());
		} catch (java.io.IOException e) {
			throw new IllegalStateException("Fallo el request HTTP a " + request.uri(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Request interrumpido a " + request.uri(), e);
		}
	}
}
