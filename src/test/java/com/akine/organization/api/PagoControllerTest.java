package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IntentoDePagoView;
import com.akine.organization.application.PagoService;
import com.akine.organization.spi.Adicional;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.spi.Servicio;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.PagoNoAdmitidoException;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP del pago de la suscripcion desde el centro (spec §6.1, §6.4, §7). */
@WebMvcTest(PagoController.class)
@Import(ApiSliceSecurityConfig.class)
class PagoControllerTest {

	private static final String RUTA = "/api/v1/organizations/7/subscription/pagos";
	private static final UUID INTENTO = UUID.fromString("7f0c1c1e-2f6e-4a63-9c52-0d5f3a1b9a10");

	@Autowired private MockMvc mockMvc;
	@MockitoBean private PagoService pagos;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("Crear devuelve 201 con la URL de Checkout Pro")
	void crear_201() throws Exception {
		given(pagos.crear(7L, 3, 1L, "clave-1")).willReturn(new PagoService.PagoIniciado(INTENTO, "https://mp/init"));

		mockMvc.perform(crear())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.intentoId").value(INTENTO.toString()))
				.andExpect(jsonPath("$.initPoint").value("https://mp/init"));
	}

	@Test
	@DisplayName("Falta un precio: 409 precio-no-definido con el concepto")
	void crear_sin_precio_409() throws Exception {
		given(pagos.crear(anyLong(), anyInt(), anyLong(), anyString()))
				.willThrow(new PrecioNoDefinidoException(ConceptoDePrecio.ADICIONAL, "IA", null));

		mockMvc.perform(crear())
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("precio-no-definido")))
				.andExpect(jsonPath("$.concepto").value("ADICIONAL"))
				.andExpect(jsonPath("$.codigo").value("IA"));
	}

	@Test
	@DisplayName("Suscripcion suspendida por la plataforma: 409 pago-no-admitido")
	void crear_suspendida_409() throws Exception {
		given(pagos.crear(anyLong(), anyInt(), anyLong(), anyString()))
				.willThrow(new PagoNoAdmitidoException(SubscriptionStatus.SUSPENDIDA));

		mockMvc.perform(crear())
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("pago-no-admitido")))
				.andExpect(jsonPath("$.estado").value("SUSPENDIDA"));
	}

	@Test
	@DisplayName("Mercado Pago no responde: 502 pago-no-disponible sin el detalle tecnico")
	void crear_mp_caido_502() throws Exception {
		given(pagos.crear(anyLong(), anyInt(), anyLong(), anyString()))
				.willThrow(new PagoNoDisponibleException("Mercado Pago respondio 500 al crear la preferencia"));

		mockMvc.perform(crear())
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.type").value(endsWith("pago-no-disponible")))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("500"))));
	}

	@Test
	@DisplayName("Pago en linea apagado: 404 al ver y al listar")
	void apagado_404() throws Exception {
		given(pagos.ver(7L, INTENTO)).willThrow(new IntentoDePagoNotFoundException("apagado"));
		given(pagos.listar(7L)).willThrow(new IntentoDePagoNotFoundException("apagado"));

		mockMvc.perform(get(RUTA + "/" + INTENTO).with(ApiActors.miembro(1L))).andExpect(status().isNotFound());
		mockMvc.perform(get(RUTA).with(ApiActors.miembro(1L))).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("Ver y listar devuelven el estado real del intento")
	void ver_y_listar() throws Exception {
		given(pagos.ver(7L, INTENTO)).willReturn(vista());
		given(pagos.listar(7L)).willReturn(List.of(vista()));

		mockMvc.perform(get(RUTA + "/" + INTENTO).with(ApiActors.miembro(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("APROBADO"))
				.andExpect(jsonPath("$.montoMensualUsd").value(15.00))
				.andExpect(jsonPath("$.totalUsd").value(45.00))
				.andExpect(jsonPath("$.arsPorUsd").value(2000.00))
				.andExpect(jsonPath("$.total").value(90000.00));
		mockMvc.perform(get(RUTA).with(ApiActors.miembro(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].estado").value("APROBADO"));
	}

	private static MockHttpServletRequestBuilder crear() {
		return post(RUTA).with(ApiActors.miembro(1L)).header("Idempotency-Key", "clave-1")
				.contentType(MediaType.APPLICATION_JSON).content("{\"meses\":3}");
	}

	private static IntentoDePagoView vista() {
		Instant creado = Instant.parse("2026-11-27T12:00:00Z");
		return new IntentoDePagoView(INTENTO, EstadoDeIntento.APROBADO, "BASE", EnumSet.of(Servicio.KINESIOLOGIA),
				EnumSet.noneOf(Adicional.class), 3, new BigDecimal("15.00"), new BigDecimal("0.00"),
				new BigDecimal("45.00"), new BigDecimal("2000.00"), new BigDecimal("90000.00"), "ARS", "https://mp/init",
				null, 9L, creado, creado.plusSeconds(86400),
				creado.plusSeconds(60));
	}
}
