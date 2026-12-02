package com.akine.organization.application;

import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.PreferenciaCreada;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Apoyo de los IT del pago con Mercado Pago: la pasarela falsa y el camino HTTP real (alta,
 * login, contexto, crear el intento). Propiedades comunes en {@link #PROPIEDADES}.
 */
final class PagoItSoporte {

	static final String PASSWORD = "Sintetica-Akine-2026";
	static final String INIT_POINT = "https://mercadopago.test/checkout?pref=";
	static final String RUTA_NOTIFICACIONES = "/api/v1/public/mercadopago/notificaciones";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final int puerto;
	private final JdbcTemplate jdbc;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	PagoItSoporte(int puerto, JdbcTemplate jdbc) {
		this.puerto = puerto;
		this.jdbc = jdbc;
	}

	@TestConfiguration
	static class ConPasarelaFalsa {

		@Bean
		@Primary
		PasarelaFalsa pasarelaFalsa() {
			return new PasarelaFalsa();
		}
	}

	/** Anota lo que se le pidio, responde una preferencia sintetica y los pagos que el test cargue. */
	static class PasarelaFalsa implements PasarelaDePago {

		final List<SolicitudDePreferencia> pedidas = new CopyOnWriteArrayList<>();
		final Map<String, PagoInformado> pagos = new ConcurrentHashMap<>();
		final Map<UUID, PagoInformado> porReferencia = new ConcurrentHashMap<>();
		/** Si esta puesta, crear la preferencia o buscar por referencia la lanza (Mercado Pago caido). */
		volatile RuntimeException falla;

		void limpiar() {
			pedidas.clear();
			pagos.clear();
			porReferencia.clear();
			falla = null;
		}

		@Override
		public PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud) {
			pedidas.add(solicitud);
			if (falla != null) {
				throw falla;
			}
			String id = "pref-" + solicitud.referencia();
			return new PreferenciaCreada(id, INIT_POINT + id);
		}

		@Override
		public Optional<PagoInformado> consultarPago(String pagoId) {
			return Optional.ofNullable(pagos.get(pagoId));
		}

		@Override
		public Optional<PagoInformado> buscarPorReferencia(UUID referencia) {
			if (falla != null) {
				throw falla;
			}
			return Optional.ofNullable(porReferencia.get(referencia));
		}

		// ---- Debito automatico (V68) ----

		final List<SolicitudDeSuscripcion> suscripcionesPedidas = new CopyOnWriteArrayList<>();
		final Map<String, java.math.BigDecimal> montosCambiados = new ConcurrentHashMap<>();
		final List<String> canceladas = new CopyOnWriteArrayList<>();
		final Map<String, SuscripcionInformada> suscripciones = new ConcurrentHashMap<>();
		/** Si esta puesta, toda operacion del debito la lanza (Mercado Pago caido). */
		volatile RuntimeException fallaDebito;
		/** Si esta puesta, cancelar la lanza aunque consultar responda (suscripcion ya cancelada alla). */
		volatile RuntimeException fallaCancelar;

		void limpiarDebito() {
			suscripcionesPedidas.clear();
			montosCambiados.clear();
			canceladas.clear();
			suscripciones.clear();
			fallaDebito = null;
			fallaCancelar = null;
		}

		@Override
		public SuscripcionCreada crearSuscripcion(SolicitudDeSuscripcion solicitud) {
			suscripcionesPedidas.add(solicitud);
			if (fallaDebito != null) {
				throw fallaDebito;
			}
			String id = "pre-" + solicitud.referencia();
			suscripciones.put(id, new SuscripcionInformada(id, "pending", solicitud.referencia(), solicitud.montoArs(), null));
			return new SuscripcionCreada(id, INIT_POINT + id);
		}

		@Override
		public Optional<SuscripcionInformada> consultarSuscripcion(String preapprovalId) {
			if (fallaDebito != null) {
				throw fallaDebito;
			}
			return Optional.ofNullable(suscripciones.get(preapprovalId));
		}

		@Override
		public void cambiarMonto(String preapprovalId, java.math.BigDecimal montoArs) {
			if (fallaDebito != null) {
				throw fallaDebito;
			}
			montosCambiados.put(preapprovalId, montoArs);
		}

		@Override
		public void cancelarSuscripcion(String preapprovalId) {
			if (fallaDebito != null) {
				throw fallaDebito;
			}
			if (fallaCancelar != null) {
				throw fallaCancelar;
			}
			canceladas.add(preapprovalId);
		}
	}

	/** Un id de pago de Mercado Pago sintetico y unico: {@code pago_mp_id} es unique global. */
	static String pagoIdNuevo() {
		return String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE));
	}

	static PagoInformado pago(String pagoId, String status, BigDecimal monto, UUID referencia) {
		return new PagoInformado(pagoId, status, status + "_sintetico", monto, "ARS", referencia);
	}

	record Sesion(long organizationId, long consultorioId, String email, String token) {
	}

	record Respuesta(int status, String body) {

		JsonNode json() {
			return JSON.readTree(body);
		}

		String texto(String campo) {
			JsonNode valor = json().get(campo);
			return valor == null || valor.isNull() ? null : valor.asString();
		}
	}

	static String rutaSuscripcion(Sesion s) {
		return "/api/v1/organizations/" + s.organizationId() + "/subscription";
	}

	/** Centro con precios cargados y un intento de {@code meses} creado por HTTP; devuelve su referencia. */
	UUID intentoCreado(Sesion s, int meses) {
		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":" + meses + "}",
				UUID.randomUUID().toString());
		assertThat(creado.status()).as(creado.body()).isEqualTo(201);
		return UUID.fromString(creado.texto("intentoId"));
	}

	/** Tipo de cambio con centavos de {@link #cargarPrecios}: el total en pesos se redondea. */
	static final BigDecimal ARS_POR_USD = new BigDecimal("1234.56");

	/**
	 * Precios vigentes en dolares para el plan del centro con sus tres combinaciones de servicios y la
	 * IA, un escalon de 3 meses y un tipo de cambio.
	 */
	void cargarPrecios(long organizationId) {
		String plan = jdbc.queryForObject("""
				SELECT p.code FROM subscription s JOIN plan p ON p.id = s.plan_id WHERE s.organization_id = ?""",
				String.class, organizationId);
		jdbc.update("""
				INSERT INTO precio (concepto, codigo, servicios, monto_mensual, vigente_desde, cargado_por) VALUES
				  ('PLAN', ?, 'ACTIVIDADES', 10.00, clock_timestamp() - interval '1 day', 1),
				  ('PLAN', ?, 'KINESIOLOGIA', 15.00, clock_timestamp() - interval '1 day', 1),
				  ('PLAN', ?, 'AMBOS', 20.00, clock_timestamp() - interval '1 day', 1),
				  ('ADICIONAL', 'IA', NULL, 15.00, clock_timestamp() - interval '1 day', 1)""", plan, plan, plan);
		jdbc.update("""
				INSERT INTO descuento_por_meses (meses_desde, porcentaje, vigente_desde, cargado_por)
				VALUES (3, 10.00, clock_timestamp() - interval '1 day', 1)""");
		jdbc.update("""
				INSERT INTO tipo_de_cambio (ars_por_usd, vigente_desde, cargado_por)
				VALUES (?, clock_timestamp() - interval '1 day', 1)""", ARS_POR_USD);
	}

	/** Alta self-service, activacion, login y seleccion de contexto, por el camino real. */
	Sesion altaCompleta(String etiqueta) {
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

	String login(String email) {
		Respuesta login = post("/api/v1/auth/login", null,
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}", null);
		assertThat(login.status()).as(login.body()).isEqualTo(200);
		return login.texto("accessToken");
	}

	Respuesta seleccionar(String preContexto, long organizationId, long consultorioId) {
		return post("/api/v1/auth/context", preContexto,
				"{\"organizationId\":" + organizationId + ",\"consultorioId\":" + consultorioId + "}", null);
	}

	Respuesta get(String ruta, String token) {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(ruta)).GET();
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return ejecutar(builder.build());
	}

	Respuesta post(String ruta, String token, String cuerpo, String idempotencyKey) {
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

	/** Notificacion de pago como la manda Mercado Pago: query y cuerpo, sin sesion ni firma. */
	Respuesta notificar(String pagoId) {
		return post(RUTA_NOTIFICACIONES + "?type=payment&data.id=" + pagoId, null,
				"{\"action\":\"payment.updated\",\"type\":\"payment\",\"data\":{\"id\":\"" + pagoId + "\"}}", null);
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
