package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.PreferenciaCreada;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Mercado Pago por REST contra un servidor falso (spec §9). */
class MercadoPagoPasarelaTest {

	private static final String BASE = "https://mp.test";
	private static final UUID REFERENCIA = UUID.fromString("7f0c1c1e-2f6e-4a63-9c52-0d5f3a1b9a10");
	private static final String RETORNO = "https://akine.test/organizacion/suscripcion?pago=" + REFERENCIA;

	private MockRestServiceServer servidor;
	private MercadoPagoPasarela pasarela;

	@BeforeEach
	void preparar() {
		RestClient.Builder builder = RestClient.builder();
		servidor = MockRestServiceServer.bindTo(builder).build();
		pasarela = new MercadoPagoPasarela(builder, propiedades());
	}

	@Test
	@DisplayName("La preferencia lleva el total congelado, la referencia, las URL de retorno y el vencimiento")
	void crearPreferencia() {
		servidor.expect(once(), requestTo(BASE + "/checkout/preferences"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer TEST-token"))
				.andExpect(jsonPath("$.items[0].unit_price").value(60000.50))
				.andExpect(jsonPath("$.items[0].quantity").value(1))
				.andExpect(jsonPath("$.items[0].currency_id").value("ARS"))
				.andExpect(jsonPath("$.external_reference").value(REFERENCIA.toString()))
				.andExpect(jsonPath("$.notification_url").value("https://api.akine.test/notificaciones"))
				.andExpect(jsonPath("$.back_urls.success").value(RETORNO))
				.andExpect(jsonPath("$.back_urls.pending").value(RETORNO))
				.andExpect(jsonPath("$.back_urls.failure").value(RETORNO))
				.andExpect(jsonPath("$.auto_return").value("approved"))
				.andExpect(jsonPath("$.payment_methods.installments").value(1))
				.andExpect(jsonPath("$.expires").value(true))
				.andExpect(jsonPath("$.expiration_date_to").value("2026-11-28T15:00:00.000+00:00"))
				.andExpect(jsonPath("$.payer.email").value("admin@centro.test"))
				.andRespond(withSuccess("{\"id\":\"pref-1\",\"init_point\":\"https://mp.test/init\"}",
						MediaType.APPLICATION_JSON));

		PreferenciaCreada creada = pasarela.crearPreferencia(new SolicitudDePreferencia(REFERENCIA,
				"AKINE — Inicial — 2 meses", new BigDecimal("60000.50"), "ARS",
				Instant.parse("2026-11-28T15:00:00Z"), "admin@centro.test"));

		assertThat(creada.preferenciaId()).isEqualTo("pref-1");
		assertThat(creada.initPoint()).isEqualTo("https://mp.test/init");
		servidor.verify();
	}

	@Test
	@DisplayName("Con retorno http (desarrollo local) no manda auto_return: Mercado Pago lo rechaza con 400")
	void sinAutoReturnConRetornoHttp() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer local = MockRestServiceServer.bindTo(builder).build();
		MercadoPagoPasarela enLocal = new MercadoPagoPasarela(builder, new MercadoPagoProperties(true, BASE,
				"TEST-token", "secreto", "https://api.akine.test/notificaciones", "http://localhost:4299",
				Duration.ofSeconds(1), Duration.ofSeconds(1)));
		local.expect(once(), requestTo(BASE + "/checkout/preferences"))
				.andExpect(jsonPath("$.back_urls.success").value(
						"http://localhost:4299/organizacion/suscripcion?pago=" + REFERENCIA))
				.andExpect(jsonPath("$.auto_return").doesNotExist())
				.andRespond(withSuccess("{\"id\":\"pref-3\",\"init_point\":\"https://mp.test/init\"}",
						MediaType.APPLICATION_JSON));

		enLocal.crearPreferencia(new SolicitudDePreferencia(REFERENCIA, "AKINE — Inicial — 1 mes",
				new BigDecimal("18000"), "ARS", Instant.parse("2026-11-28T15:00:00Z"), null));

		local.verify();
	}

	@Test
	@DisplayName("Una compra directa vuelve a su pagina de resultado (tramo B)")
	void preferenciaDeCompraDirecta() {
		String resultado = "https://akine.test/compra/resultado?ref=" + REFERENCIA;
		servidor.expect(once(), requestTo(BASE + "/checkout/preferences"))
				.andExpect(jsonPath("$.back_urls.success").value(resultado))
				.andExpect(jsonPath("$.back_urls.failure").value(resultado))
				.andExpect(jsonPath("$.payer.email").value("compra@centro.test"))
				.andRespond(withSuccess("{\"id\":\"pref-2\",\"init_point\":\"https://mp.test/init\"}",
						MediaType.APPLICATION_JSON));

		pasarela.crearPreferencia(new SolicitudDePreferencia(REFERENCIA, "AKINE — Inicial — 1 mes",
				BigDecimal.TEN, "ARS", Instant.parse("2026-11-28T15:00:00Z"), "compra@centro.test",
				"/compra/resultado?ref=" + REFERENCIA));

		assertThat(pasarela.urlPublica("/compra/resultado?ref=x")).isEqualTo("https://akine.test/compra/resultado?ref=x");
		servidor.verify();
	}

	@Test
	@DisplayName("Una preferencia sin init_point no sirve: pago-no-disponible")
	void preferenciaIncompleta() {
		servidor.expect(once(), requestTo(BASE + "/checkout/preferences"))
				.andRespond(withSuccess("{\"id\":\"pref-1\"}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> pasarela.crearPreferencia(new SolicitudDePreferencia(REFERENCIA, "t",
				BigDecimal.TEN, "ARS", Instant.parse("2026-11-28T15:00:00Z"), null)))
				.isInstanceOf(PagoNoDisponibleException.class);
	}

	@Test
	@DisplayName("Consultar un pago lo mapea; 404 es vacio")
	void consultarPago() {
		servidor.expect(once(), requestTo(BASE + "/v1/payments/123"))
				.andRespond(withSuccess("""
						{"id": 123, "status": "approved", "status_detail": "accredited",
						 "transaction_amount": 60000.50, "currency_id": "ARS",
						 "external_reference": "%s"}""".formatted(REFERENCIA), MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(BASE + "/v1/payments/999"))
				.andRespond(withStatus(HttpStatus.NOT_FOUND).body("{\"message\":\"Payment not found\"}")
						.contentType(MediaType.APPLICATION_JSON));

		Optional<PagoInformado> pago = pasarela.consultarPago("123");

		assertThat(pago).hasValueSatisfying(p -> {
			assertThat(p.pagoId()).isEqualTo("123");
			assertThat(p.status()).isEqualTo("approved");
			assertThat(p.statusDetail()).isEqualTo("accredited");
			assertThat(p.monto()).isEqualByComparingTo("60000.50");
			assertThat(p.moneda()).isEqualTo("ARS");
			assertThat(p.referenciaExterna()).isEqualTo(REFERENCIA);
		});
		assertThat(pasarela.consultarPago("999")).isEmpty();
	}

	@Test
	@DisplayName("La busqueda por referencia toma el primer resultado (el mas nuevo); sin resultados es vacio")
	void buscarPorReferencia() {
		servidor.expect(once(), requestTo(org.hamcrest.Matchers.startsWith(BASE + "/v1/payments/search?")))
				.andExpect(queryParam("external_reference", REFERENCIA.toString()))
				.andExpect(queryParam("sort", "date_created"))
				.andExpect(queryParam("criteria", "desc"))
				.andRespond(withSuccess("""
						{"results": [
						  {"id": 2, "status": "approved", "transaction_amount": 10, "currency_id": "ARS",
						   "external_reference": "no-es-uuid"},
						  {"id": 1, "status": "rejected"}]}""", MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(org.hamcrest.Matchers.startsWith(BASE + "/v1/payments/search?")))
				.andRespond(withSuccess("{\"results\": []}", MediaType.APPLICATION_JSON));

		Optional<PagoInformado> pago = pasarela.buscarPorReferencia(REFERENCIA);

		assertThat(pago).hasValueSatisfying(p -> {
			assertThat(p.pagoId()).isEqualTo("2");
			assertThat(p.referenciaExterna()).isNull();
		});
		assertThat(pasarela.buscarPorReferencia(REFERENCIA)).isEmpty();
	}

	@Test
	@DisplayName("Un 4xx o un 5xx es pago-no-disponible, sin causa que arrastre el cuerpo de Mercado Pago")
	void errores() {
		servidor.expect(once(), requestTo(BASE + "/v1/payments/123"))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"message\":\"payer@correo.test\"}")
						.contentType(MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(org.hamcrest.Matchers.startsWith(BASE + "/v1/payments/search?")))
				.andRespond(withServerError());

		assertThatThrownBy(() -> pasarela.consultarPago("123"))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("401")
				.hasMessageNotContaining("payer@")
				.hasNoCause();
		assertThatThrownBy(() -> pasarela.buscarPorReferencia(REFERENCIA))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("500")
				.hasNoCause();
	}

	@Test
	@DisplayName("Si Mercado Pago no responde (corte o timeout) es pago-no-disponible, sin arrastrar la causa de red")
	void sin_respuesta() {
		servidor.expect(once(), requestTo(BASE + "/v1/payments/123"))
				.andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertThatThrownBy(() -> pasarela.consultarPago("123"))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("no respondio")
				.hasNoCause();
	}

	@Test
	@DisplayName("Prendido, la configuracion arma la pasarela real; sin access token no arranca")
	void configuracion() {
		MercadoPagoConfig config = new MercadoPagoConfig();

		PasarelaDePago real = config.mercadoPagoPasarela(propiedades(), sinEnlaces());
		assertThat(real).isInstanceOf(MercadoPagoPasarela.class);
		assertThat(real.habilitada()).isTrue();
		assertThatThrownBy(() -> config.mercadoPagoPasarela(new MercadoPagoProperties(true, BASE, " ", null,
				"https://api.akine.test/notificaciones", "https://akine.test", Duration.ofSeconds(1),
				Duration.ofSeconds(1)), sinEnlaces()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AKINE_MP_ACCESS_TOKEN");
	}

	@Test
	@DisplayName("Apagado, la pasarela no habilita nada y no consulta")
	void apagada() {
		PasarelaDePago apagada = new MercadoPagoConfig().pasarelaApagada();

		assertThat(apagada.habilitada()).isFalse();
		assertThat(apagada.consultarPago("1")).isEmpty();
		assertThat(apagada.buscarPorReferencia(REFERENCIA)).isEmpty();
		assertThatThrownBy(() -> apagada.crearPreferencia(new SolicitudDePreferencia(REFERENCIA, "t", BigDecimal.TEN,
				"ARS", Instant.parse("2026-11-28T15:00:00Z"), null))).isInstanceOf(PagoNoDisponibleException.class);
	}

	@Test
	@DisplayName("Un cuerpo que no es objeto o un pago sin id es pago-no-disponible")
	void cuerposQueNoSirven() {
		servidor.expect(once(), requestTo(BASE + "/v1/payments/1"))
				.andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(BASE + "/v1/payments/2"))
				.andRespond(withSuccess("{\"status\":\"approved\"}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> pasarela.consultarPago("1")).isInstanceOf(PagoNoDisponibleException.class);
		assertThatThrownBy(() -> pasarela.consultarPago("2")).isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("sin id");
	}

	@Test
	@DisplayName("La suscripcion lleva auto_recurring mensual en pesos, la referencia y el retorno con ?debito=")
	void crea_suscripcion_con_auto_recurring() {
		Instant inicio = Instant.now().plus(Duration.ofDays(10)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
		servidor.expect(once(), requestTo(BASE + "/preapproval"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(jsonPath("$.external_reference").value(REFERENCIA.toString()))
				.andExpect(jsonPath("$.payer_email").value("pagador@centro.test"))
				.andExpect(jsonPath("$.status").value("pending"))
				.andExpect(jsonPath("$.back_url").value("https://akine.test/organizacion/suscripcion?debito=" + REFERENCIA))
				.andExpect(jsonPath("$.auto_recurring.frequency").value(1))
				.andExpect(jsonPath("$.auto_recurring.frequency_type").value("months"))
				.andExpect(jsonPath("$.auto_recurring.transaction_amount").value(45000.00))
				.andExpect(jsonPath("$.auto_recurring.currency_id").value("ARS"))
				.andExpect(jsonPath("$.auto_recurring.start_date").exists())
				.andRespond(withSuccess("{\"id\":\"pre-1\",\"init_point\":\"https://mp.test/sub\"}",
						MediaType.APPLICATION_JSON));

		PasarelaDePago.SuscripcionCreada creada = pasarela.crearSuscripcion(new PasarelaDePago.SolicitudDeSuscripcion(
				REFERENCIA, "AKINE — Inicial — mensual", new BigDecimal("45000.00"), "pagador@centro.test", inicio));

		assertThat(creada.preapprovalId()).isEqualTo("pre-1");
		assertThat(creada.initPoint()).isEqualTo("https://mp.test/sub");
		servidor.verify();
	}

	@Test
	@DisplayName("Cambiar el monto hace PUT con transaction_amount; un cobro autorizado trae su pago")
	void cambiar_monto_hace_put_con_transaction_amount() {
		servidor.expect(once(), requestTo(BASE + "/preapproval/pre-1"))
				.andExpect(method(HttpMethod.PUT))
				.andExpect(jsonPath("$.auto_recurring.transaction_amount").value(50000.00))
				.andRespond(withSuccess("{\"id\":\"pre-1\"}", MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(BASE + "/authorized_payments/77"))
				.andRespond(withSuccess("""
						{"id":77,"preapproval_id":"pre-1","transaction_amount":50000.00,"currency_id":"ARS",
						 "payment":{"id":9001,"status":"approved"}}""", MediaType.APPLICATION_JSON));

		pasarela.cambiarMonto("pre-1", new BigDecimal("50000.00"));
		Optional<PasarelaDePago.CobroAutorizado> cobro = pasarela.consultarCobroAutorizado("77");

		assertThat(cobro).get().satisfies(c -> {
			assertThat(c.preapprovalId()).isEqualTo("pre-1");
			assertThat(c.monto()).isEqualByComparingTo("50000.00");
			assertThat(c.pagoId()).isEqualTo("9001");
			assertThat(c.estadoPago()).isEqualTo("approved");
		});
		servidor.verify();
	}

	@Test
	@DisplayName("La conciliacion busca los cobros por preapproval_id; un 404 es lista vacia")
	void buscar_cobros_autorizados() {
		servidor.expect(once(), requestTo(org.hamcrest.Matchers.startsWith(BASE + "/authorized_payments/search")))
				.andExpect(queryParam("preapproval_id", "pre-1"))
				.andRespond(withSuccess("""
						{"results":[
						  {"id":77,"preapproval_id":"pre-1","transaction_amount":42000.00,"currency_id":"ARS",
						   "payment":{"id":9001,"status":"approved"}},
						  {"id":78,"preapproval_id":"pre-1","transaction_amount":42000.00,"currency_id":"ARS"},
						  {"preapproval_id":"pre-1"}
						]}""", MediaType.APPLICATION_JSON));
		servidor.expect(once(), requestTo(org.hamcrest.Matchers.startsWith(BASE + "/authorized_payments/search")))
				.andRespond(withStatus(HttpStatus.NOT_FOUND));

		var cobros = pasarela.buscarCobrosAutorizados("pre-1");

		assertThat(cobros).hasSize(2);
		assertThat(cobros.get(0).pagoId()).isEqualTo("9001");
		assertThat(cobros.get(1).pagoId()).isNull();
		assertThat(pasarela.buscarCobrosAutorizados("pre-2")).isEmpty();
		servidor.verify();
	}

	private static MercadoPagoProperties propiedades() {
		return new MercadoPagoProperties(true, BASE, "TEST-token", "secreto",
				"https://api.akine.test/notificaciones", "https://akine.test", Duration.ofSeconds(1),
				Duration.ofSeconds(1));
	}

	private static org.springframework.beans.factory.ObjectProvider<com.akine.platform.spi.tenant.EnlacesPublicos> sinEnlaces() {
		return new org.springframework.beans.factory.support.StaticListableBeanFactory()
				.getBeanProvider(com.akine.platform.spi.tenant.EnlacesPublicos.class);
	}
}
