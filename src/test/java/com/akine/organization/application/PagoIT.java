package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Respuesta;
import com.akine.organization.application.PagoItSoporte.Sesion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.akine.organization.application.PagoItSoporte.INIT_POINT;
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
@Import({TestcontainersConfiguration.class, PagoItSoporte.ConPasarelaFalsa.class})
class PagoIT {

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired PasarelaFalsa pasarela;

	private PagoItSoporte soporte;

	@BeforeEach
	void limpiar() {
		pasarela.limpiar();
		soporte = new PagoItSoporte(puerto, jdbc);
	}

	@Test
	void crearCongelaLaCotizacionYDevuelveInitPoint() {
		Sesion s = altaCompleta("pago-crear");
		cargarPrecios(s.organizationId());

		Respuesta cotizacion = get(rutaSuscripcion(s) + "/cotizacion?meses=3", s.token());
		assertThat(cotizacion.status()).as(cotizacion.body()).isEqualTo(200);
		BigDecimal cotizado = cotizacion.json().get("totalArs").decimalValue();
		BigDecimal cotizadoUsd = cotizacion.json().get("totalUsd").decimalValue();
		assertThat(cotizacion.json().get("arsPorUsd").decimalValue()).isEqualByComparingTo(PagoItSoporte.ARS_POR_USD);
		assertThat(cotizado).as("el total en pesos es el de dolares al tipo de cambio, HALF_UP")
				.isEqualByComparingTo(cotizadoUsd.multiply(PagoItSoporte.ARS_POR_USD)
						.setScale(2, java.math.RoundingMode.HALF_UP));

		String clave = UUID.randomUUID().toString();
		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":3}", clave);
		assertThat(creado.status()).as(creado.body()).isEqualTo(201);
		String intentoId = creado.json().get("intentoId").asString();
		assertThat(creado.json().get("initPoint").asString()).isEqualTo(INIT_POINT + "pref-" + intentoId);

		Map<String, Object> fila = jdbc.queryForMap("""
				SELECT total, total_usd, ars_por_usd, monto_mensual_usd, estado, preferencia_id, meses
				  FROM intento_de_pago WHERE referencia = ?::uuid""", intentoId);
		assertThat((BigDecimal) fila.get("total")).isEqualByComparingTo(cotizado);
		assertThat((BigDecimal) fila.get("total_usd")).isEqualByComparingTo(cotizadoUsd);
		assertThat((BigDecimal) fila.get("ars_por_usd")).isEqualByComparingTo(PagoItSoporte.ARS_POR_USD);
		assertThat((BigDecimal) fila.get("total")).as("intento: ARS = USD x tipo de cambio")
				.isEqualByComparingTo(((BigDecimal) fila.get("total_usd")).multiply((BigDecimal) fila.get("ars_por_usd"))
						.setScale(2, java.math.RoundingMode.HALF_UP));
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
		assertThat(visto.json().get("totalUsd").decimalValue()).isEqualByComparingTo(cotizadoUsd);
		assertThat(visto.json().get("arsPorUsd").decimalValue()).isEqualByComparingTo(PagoItSoporte.ARS_POR_USD);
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

	/** Mercado Pago caido: 502, el intento queda RECHAZADO y la misma clave vuelve a dar 502 sin otro intento. */
	@Test
	void mercadoPagoCaido_502YElIntentoQuedaRechazado() {
		Sesion s = altaCompleta("pago-mp-caido");
		cargarPrecios(s.organizationId());
		pasarela.falla = new IllegalStateException("conexion rechazada");
		String clave = UUID.randomUUID().toString();

		Respuesta creado = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":1}", clave);

		assertThat(creado.status()).as(creado.body()).isEqualTo(502);
		assertThat(creado.texto("type")).endsWith("pago-no-disponible");
		Map<String, Object> fila = jdbc.queryForMap(
				"SELECT referencia, estado, detalle_estado_mp FROM intento_de_pago WHERE organization_id = ?",
				s.organizationId());
		assertThat(fila.get("estado")).isEqualTo("RECHAZADO");
		assertThat(fila.get("detalle_estado_mp")).isEqualTo("Error inesperado al crear la preferencia");

		Respuesta repetido = post(rutaSuscripcion(s) + "/pagos", s.token(), "{\"meses\":1}", clave);
		assertThat(repetido.status()).as(repetido.body()).isEqualTo(502);
		assertThat(intentosDe(s.organizationId())).isEqualTo(1);

		// Leer un intento abierto con Mercado Pago caido responde con lo guardado.
		pasarela.falla = null;
		UUID abierto = soporte.intentoCreado(s, 1);
		pasarela.falla = new IllegalStateException("conexion rechazada");
		Respuesta visto = get(rutaSuscripcion(s) + "/pagos/" + abierto, s.token());
		assertThat(visto.status()).as(visto.body()).isEqualTo(200);
		assertThat(visto.texto("estado")).isEqualTo("CREADO");
	}

	@Test
	void preciosPublicosSinSesion() {
		Respuesta respuesta = get("/api/v1/public/precios", null);

		assertThat(respuesta.status()).as("la landing los lee sin token: " + respuesta.body()).isEqualTo(200);	}

	// ------------------------------------------------------------------ apoyo

	private static String rutaSuscripcion(Sesion s) {
		return PagoItSoporte.rutaSuscripcion(s);
	}

	private int intentosDe(long organizationId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM intento_de_pago WHERE organization_id = ?",
				Integer.class, organizationId);
	}

	private void cargarPrecios(long organizationId) {
		soporte.cargarPrecios(organizationId);
	}

	private Sesion altaCompleta(String etiqueta) {
		return soporte.altaCompleta(etiqueta);
	}

	private String login(String email) {
		return soporte.login(email);
	}

	private Respuesta seleccionar(String preContexto, long organizationId, long consultorioId) {
		return soporte.seleccionar(preContexto, organizationId, consultorioId);
	}

	private void cerrarPorFaltaDePago(long organizationId) {
		jdbc.update("""
				UPDATE subscription SET status = 'ACTIVA', prueba_hasta = NULL,
				       pagado_hasta = now() - interval '19 days'
				 WHERE organization_id = ?""", organizationId);
	}

	private Respuesta get(String ruta, String token) {
		return soporte.get(ruta, token);
	}

	private Respuesta post(String ruta, String token, String cuerpo, String idempotencyKey) {
		return soporte.post(ruta, token, cuerpo, idempotencyKey);
	}
}
