package com.akine.organization.api;

import com.akine.organization.application.CompraDirectaService;
import com.akine.organization.application.CompraDirectaService.CompraIniciada;
import com.akine.organization.application.CompraDirectaService.EstadoDeCompraView;
import com.akine.organization.application.EstadoPublicoDeCompra;
import com.akine.organization.application.IdempotencyKeyConflictException;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.TerminosDelPedidoException;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la compra directa desde la landing (28/11/2026, tramo B). */
@WebMvcTest(CompraDirectaController.class)
@Import(ApiSliceSecurityConfig.class)
class CompraDirectaControllerTest {

	private static final UUID REFERENCIA = UUID.fromString("5b1f0d7e-3a2c-4e8b-9d61-2c4f6a8b0e13");
	private static final String RUTA = CompraDirectaController.BASE;
	private static final String CUERPO = """
			{"planCode":"BASE","servicios":["KINESIOLOGIA","ACTIVIDADES"],"adicionales":["IA"],"meses":3,
			 "nombre":"Ana","apellido":"Gomez","email":"ana@centro.test","nombreCentro":"Centro Norte",
			 "aceptaTerminos":true,"versionTerminos":"2026-11-28"}""";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private CompraDirectaService service;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("Sin sesion, crea la compra y responde 201 con la referencia y el initPoint")
	void comprar_201() throws Exception {
		given(service.crear(any(), eq("clave-1"))).willReturn(new CompraIniciada(REFERENCIA, "https://mp.test/init"));

		mockMvc.perform(post(RUTA).header("Idempotency-Key", "clave-1")
						.contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.referencia").value(REFERENCIA.toString()))
				.andExpect(jsonPath("$.initPoint").value("https://mp.test/init"));

		ArgumentCaptor<CompraDirectaService.Pedido> pedido = ArgumentCaptor.forClass(CompraDirectaService.Pedido.class);
		verify(service).crear(pedido.capture(), eq("clave-1"));
		assertThat(pedido.getValue().servicios()).isEqualTo(Set.of(Servicio.KINESIOLOGIA, Servicio.ACTIVIDADES));
		assertThat(pedido.getValue().adicionales()).isEqualTo(Set.of(Adicional.IA));
		assertThat(pedido.getValue().meses()).isEqualTo(3);
		assertThat(pedido.getValue().trampa()).isNull();
	}

	@Test
	@DisplayName("Un correo invalido, sin servicios o con un adicional repetido es 400 y no llega al servicio")
	void comprar_invalido_400() throws Exception {
		mockMvc.perform(post(RUTA).header("Idempotency-Key", "clave-1").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.replace("ana@centro.test", "no-es-correo")))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(RUTA).header("Idempotency-Key", "clave-1").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.replace("[\"KINESIOLOGIA\",\"ACTIVIDADES\"]", "[]")))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(RUTA).header("Idempotency-Key", "clave-1").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.replace("[\"IA\"]", "[\"IA\",\"IA\"]")))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(service);
	}

	@Test
	@DisplayName("Terminos viejos: 400 con errors.versionTerminos; clave reusada con otro pedido: 409")
	void comprar_terminos_y_clave() throws Exception {
		given(service.crear(any(), eq("vieja"))).willThrow(new TerminosDelPedidoException("versionTerminos", "cambiaron"));
		given(service.crear(any(), eq("usada"))).willThrow(new IdempotencyKeyConflictException("usada"));

		mockMvc.perform(post(RUTA).header("Idempotency-Key", "vieja").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.versionTerminos").exists());
		mockMvc.perform(post(RUTA).header("Idempotency-Key", "usada").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith("idempotency-key-conflict")));
	}

	@Test
	@DisplayName("El estado publico trae solo estado y correo enmascarado; con el pago apagado, 404")
	void ver() throws Exception {
		given(service.ver(REFERENCIA)).willReturn(
				new EstadoDeCompraView(REFERENCIA, EstadoPublicoDeCompra.LISTA, "a•••@centro.test"));

		mockMvc.perform(get(RUTA + "/" + REFERENCIA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("LISTA"))
				.andExpect(jsonPath("$.emailEnmascarado").value("a•••@centro.test"))
				.andExpect(jsonPath("$.length()").value(3));

		UUID otra = UUID.randomUUID();
		given(service.ver(otra)).willThrow(new IntentoDePagoNotFoundException("apagado"));
		mockMvc.perform(get(RUTA + "/" + otra)).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("Campo trampa con datos invalidos y sin clave: el mismo 201 falso, sin validar ni crear nada")
	void trampa_antes_que_la_validacion() throws Exception {
		given(service.trampa()).willReturn(new CompraIniciada(REFERENCIA, "/compra/resultado?ref=" + REFERENCIA));

		mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"no-es-correo\",\"servicios\":[],\"sitioWeb\":\"https://spam.test\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.referencia").value(REFERENCIA.toString()));
		verify(service).trampa();
		verify(service, org.mockito.Mockito.never()).crear(any(), any());
	}

	@Test
	@DisplayName("Sin campo trampa, un dato invalido es el 400 de validacion de siempre, con errors por campo")
	void sin_trampa_valida_como_siempre() throws Exception {
		mockMvc.perform(post(RUTA).header("Idempotency-Key", "clave-1").contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.replace("ana@centro.test", "no-es-correo")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.email").exists());
	}
}
