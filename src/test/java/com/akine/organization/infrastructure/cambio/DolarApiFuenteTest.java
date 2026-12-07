package com.akine.organization.infrastructure.cambio;

import com.akine.organization.application.FuenteDeTipoDeCambio;
import com.akine.organization.application.FuenteDeTipoDeCambio.CotizacionPublicada;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lectura de dolarapi.com: venta, fecha opcional y cuerpos que no sirven (06/12/2026). */
class DolarApiFuenteTest {

	private static final String URL = "https://dolarapi.test/v1/dolares/oficial";

	private MockRestServiceServer servidor;
	private DolarApiFuente fuente;

	@BeforeEach
	void armar() {
		RestClient.Builder builder = RestClient.builder();
		servidor = MockRestServiceServer.bindTo(builder).build();
		fuente = new DolarApiFuente(builder,
				new TipoDeCambioProperties(true, true, "https://dolarapi.test", "oficial", Duration.ofSeconds(1)));
	}

	@Test
	@DisplayName("Toma la venta y la fecha de actualizacion")
	void venta() {
		responder("{\"compra\":1595,\"venta\":1645.5,\"fechaActualizacion\":\"2026-12-04T18:00:00.000Z\"}");

		CotizacionPublicada c = fuente.consultar();

		assertThat(c.arsPorUsd()).isEqualByComparingTo(new BigDecimal("1645.5"));
		assertThat(c.publicadaEn()).isEqualTo(Instant.parse("2026-12-04T18:00:00Z"));
		assertThat(c.fuente()).contains("oficial");
	}

	@Test
	@DisplayName("Fecha ausente o ilegible: la cotizacion vale igual, sin fecha")
	void sinFecha() {
		responder("{\"venta\":1645,\"fechaActualizacion\":\"ayer\"}");
		assertThat(fuente.consultar().publicadaEn()).isNull();
	}

	@Test
	@DisplayName("Sin venta numerica: no disponible")
	void sinVenta() {
		responder("{\"venta\":\"mucho\"}");
		assertThatThrownBy(fuente::consultar).isInstanceOf(TipoDeCambioNoDisponibleException.class);
	}

	@Test
	@DisplayName("La fuente responde 500: no disponible")
	void caida() {
		servidor.expect(requestTo(URL)).andRespond(withServerError());
		assertThatThrownBy(fuente::consultar).isInstanceOf(TipoDeCambioNoDisponibleException.class);
	}

	@Test
	@DisplayName("Apagada: la fuente cableada responde no disponible sin salir a la red")
	void apagada() {
		FuenteDeTipoDeCambio apagada = new TipoDeCambioConfig().fuenteDeTipoDeCambio(
				new TipoDeCambioProperties(false, true, "https://dolarapi.test", "oficial", Duration.ofSeconds(1)));
		assertThatThrownBy(apagada::consultar).isInstanceOf(TipoDeCambioNoDisponibleException.class);
		assertThat(new TipoDeCambioConfig().fuenteDeTipoDeCambio(
				new TipoDeCambioProperties(true, true, "https://dolarapi.test", "oficial", Duration.ofSeconds(1))))
				.isInstanceOf(DolarApiFuente.class);
	}

	private void responder(String cuerpo) {
		servidor.expect(requestTo(URL)).andRespond(withSuccess(cuerpo, MediaType.APPLICATION_JSON));
	}
}
