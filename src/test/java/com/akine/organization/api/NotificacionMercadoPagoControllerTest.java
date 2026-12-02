package com.akine.organization.api;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.ProcesadorDePago;
import com.akine.organization.application.VerificadorDeNotificacion;
import com.akine.organization.application.VerificadorDeNotificacion.Resultado;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la notificacion publica de Mercado Pago (spec §6.2). */
@WebMvcTest(NotificacionMercadoPagoController.class)
@Import(ApiSliceSecurityConfig.class)
class NotificacionMercadoPagoControllerTest {

	private static final String RUTA = NotificacionMercadoPagoController.RUTA;

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PasarelaDePago pasarela;

	@MockitoBean
	private VerificadorDeNotificacion firma;

	@MockitoBean
	private ProcesadorDePago procesador;

	@MockitoBean
	private com.akine.organization.application.ProcesadorDeDebito procesadorDeDebito;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@BeforeEach
	void prendida() {
		given(pasarela.habilitada()).willReturn(true);
		given(firma.configurado()).willReturn(true);
	}

	@Test
	@DisplayName("Firma presente e invalida: 401 y no se consulta el pago")
	void firmaInvalida_401() throws Exception {
		given(firma.verificar(anyString(), any(), any(), any())).willReturn(Resultado.INVALIDA);

		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "123")
						.header("x-signature", "ts=1,v1=abc").header("x-request-id", "r-1"))
				.andExpect(status().isUnauthorized());

		verify(pasarela, never()).consultarPago(anyString());
		verifyNoInteractions(procesador);
	}

	@Test
	@DisplayName("Firma con HMAC correcto y ts viejo (reintento de Mercado Pago): se procesa igual")
	void firmaVencida_seProcesa() throws Exception {
		given(firma.verificar(anyString(), any(), any(), any())).willReturn(Resultado.VENCIDA);
		PagoInformado pago = new PagoInformado("123", "approved", "accredited", new BigDecimal("1000.00"), "ARS",
				UUID.randomUUID());
		given(pasarela.consultarPago("123")).willReturn(Optional.of(pago));

		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "123")
						.header("x-signature", "ts=1,v1=abc").header("x-request-id", "r-1"))
				.andExpect(status().isOk());

		verify(procesador).procesar(pago);
	}

	@Test
	@DisplayName("Mercado Pago no responde al consultar el pago: 500 para que reintente")
	void mercadoPagoCaido_500() throws Exception {
		given(pasarela.consultarPago("123")).willThrow(new PagoNoDisponibleException("Mercado Pago respondio 503"));

		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "123"))
				.andExpect(status().isInternalServerError());

		verifyNoInteractions(procesador);
	}

	@Test
	@DisplayName("Firmada sin secreto configurado, pago que Mercado Pago no conoce: 200 sin procesar")
	void sinSecretoYPagoDesconocido_200() throws Exception {
		given(firma.configurado()).willReturn(false);
		given(pasarela.consultarPago("123")).willReturn(Optional.empty());

		mockMvc.perform(post(RUTA).param("topic", "payment").param("id", "123").header("x-signature", "ts=1,v1=abc")
						.contentType(MediaType.APPLICATION_JSON).content("no es json"))
				.andExpect(status().isOk());

		verify(firma, never()).verificar(any(), any(), any(), any());
		verifyNoInteractions(procesador);
	}

	@Test
	@DisplayName("Error inesperado al procesar: 500 para que Mercado Pago reintente")
	void errorInesperado_500() throws Exception {
		PagoInformado pago = new PagoInformado("123", "approved", null, BigDecimal.TEN, "ARS", UUID.randomUUID());
		given(pasarela.consultarPago("123")).willReturn(Optional.of(pago));
		given(procesador.procesar(pago)).willThrow(new IllegalStateException("base caida"));

		mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON)
						.content("{\"type\":\"payment\",\"data\":{\"id\":\"123\"}}"))
				.andExpect(status().isInternalServerError());
	}

	@Test
	@DisplayName("Otro tipo que payment: 200 sin procesar")
	void otroTipo_200() throws Exception {
		mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON)
						.content("{\"type\":\"merchant_order\",\"data\":{\"id\":\"123\"}}"))
				.andExpect(status().isOk());

		verify(pasarela, never()).consultarPago(anyString());
		verifyNoInteractions(procesador);
	}

	@Test
	@DisplayName("data.id no numerico: 200 y se ignora")
	void idNoNumerico_200() throws Exception {
		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "../otra-cosa"))
				.andExpect(status().isOk());

		verify(pasarela, never()).consultarPago(anyString());
		verifyNoInteractions(procesador);
	}

	@Test
	@DisplayName("Pago en linea apagado: 404")
	void apagado_404() throws Exception {
		given(pasarela.habilitada()).willReturn(false);

		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "123"))
				.andExpect(status().isNotFound());

		verifyNoInteractions(procesador);
	}
}
