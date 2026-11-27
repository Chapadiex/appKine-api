package com.akine.organization.api;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.ProcesadorDePago;
import com.akine.organization.application.VerificadorDeNotificacion;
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
	private TenantContextHolder tenantContextHolder;

	@BeforeEach
	void prendida() {
		given(pasarela.habilitada()).willReturn(true);
		given(firma.configurado()).willReturn(true);
	}

	@Test
	@DisplayName("Firma presente e invalida: 401 y no se consulta el pago")
	void firmaInvalida_401() throws Exception {
		given(firma.valida(anyString(), any(), any(), any())).willReturn(false);

		mockMvc.perform(post(RUTA).param("type", "payment").param("data.id", "123")
						.header("x-signature", "ts=1,v1=abc").header("x-request-id", "r-1"))
				.andExpect(status().isUnauthorized());

		verify(pasarela, never()).consultarPago(anyString());
		verifyNoInteractions(procesador);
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
