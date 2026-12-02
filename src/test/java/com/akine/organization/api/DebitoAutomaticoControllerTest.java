package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.DebitoAutomaticoService;
import com.akine.organization.application.DebitoAutomaticoView;
import com.akine.organization.domain.EstadoDeDebito;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.exception.DebitoAutomaticoNotFoundException;
import com.akine.organization.domain.exception.DebitoAutomaticoYaActivoException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP del debito automatico (diseno §7). */
@WebMvcTest(DebitoAutomaticoController.class)
@Import(ApiSliceSecurityConfig.class)
class DebitoAutomaticoControllerTest {

	private static final String RUTA = "/api/v1/organizations/7/subscription/debito-automatico";
	private static final UUID DEBITO = UUID.fromString("7f0c1c1e-2f6e-4a63-9c52-0d5f3a1b9a10");

	@Autowired private MockMvc mockMvc;
	@MockitoBean private DebitoAutomaticoService debitos;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	void activar_responde_init_point() throws Exception {
		given(debitos.activar(7L, "pagador@centro.test", 1L, "clave-1"))
				.willReturn(new DebitoAutomaticoService.DebitoIniciado(DEBITO, "https://mp/sub"));

		mockMvc.perform(post(RUTA).with(ApiActors.miembro(1L)).header("Idempotency-Key", "clave-1")
						.contentType(MediaType.APPLICATION_JSON).content("{\"emailPagador\":\"pagador@centro.test\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.referencia").value(DEBITO.toString()))
				.andExpect(jsonPath("$.initPoint").value("https://mp/sub"));
	}

	@Test
	void activar_sin_email_da_400_y_con_debito_vivo_409() throws Exception {
		mockMvc.perform(post(RUTA).with(ApiActors.miembro(1L)).header("Idempotency-Key", "clave-1")
						.contentType(MediaType.APPLICATION_JSON).content("{\"emailPagador\":\"no-es-correo\"}"))
				.andExpect(status().isBadRequest());

		given(debitos.activar(anyLong(), anyString(), anyLong(), anyString()))
				.willThrow(new DebitoAutomaticoYaActivoException());
		mockMvc.perform(post(RUTA).with(ApiActors.miembro(1L)).header("Idempotency-Key", "clave-2")
						.contentType(MediaType.APPLICATION_JSON).content("{\"emailPagador\":\"pagador@centro.test\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("debito-automatico-ya-activo")));
	}

	@Test
	void ver_devuelve_el_debito_y_sin_debito_da_404() throws Exception {
		Instant ahora = Instant.parse("2026-12-01T15:00:00Z");
		given(debitos.ver(7L)).willReturn(new DebitoAutomaticoView(DEBITO, EstadoDeDebito.AUTORIZADO,
				new BigDecimal("45000.00"), new BigDecimal("36.45"), null, "pagador@centro.test", null,
				ahora.plusSeconds(86400), ahora, false, false,
				List.of(new DebitoAutomaticoView.CobroDelDebito(ahora, new BigDecimal("45000.00"), EstadoDeIntento.APROBADO))));

		mockMvc.perform(get(RUTA).with(ApiActors.miembro(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("AUTORIZADO"))
				.andExpect(jsonPath("$.montoArs").value(45000.00))
				.andExpect(jsonPath("$.ultimosCobros[0].estado").value("APROBADO"));

		given(debitos.ver(7L)).willThrow(new DebitoAutomaticoNotFoundException("sin debito"));
		mockMvc.perform(get(RUTA).with(ApiActors.miembro(1L))).andExpect(status().isNotFound());
	}

	@Test
	void cancelar_responde_204() throws Exception {
		mockMvc.perform(delete(RUTA).with(ApiActors.miembro(1L))).andExpect(status().isNoContent());
		verify(debitos).cancelarPorCentro(7L, 1L);
	}

	@Test
	void cancelar_de_plataforma_responde_204() throws Exception {
		mockMvc.perform(post("/api/v1/platform/organizations/7/debito-automatico/cancelacion")
						.with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isNoContent());
		verify(debitos).cancelarPorPlataforma(7L, 1L);
		verify(authorizationGuard).requirePlatformAdmin(true);
	}
}
