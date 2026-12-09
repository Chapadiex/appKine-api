package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IaConsumoService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La pantalla de consumo de IA de la consola: solo plataforma, mes AAAA-MM, una fila por cliente con IA integrada. */
@WebMvcTest(PlatformIaConsumoController.class)
@Import(ApiSliceSecurityConfig.class)
class PlatformIaConsumoControllerTest {

	@Autowired
	private MockMvc mockMvc;
	@MockitoBean
	private IaConsumoService consumo;
	@MockitoBean
	private AuthorizationGuard authorizationGuard;
	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void responde_una_fila_por_cliente_con_totales() throws Exception {
		given(consumo.pantalla(YearMonth.of(2026, 11))).willReturn(new IaConsumoService.PantallaDeConsumo(
				YearMonth.of(2026, 11), List.of(new IaConsumoService.ClienteDelMes(7, "Kine Norte",
						IaConsumoService.EstadoDeCliente.CERCA_DEL_CUPO, 90, new BigDecimal("17"), new BigDecimal("17.5"),
						new BigDecimal("20"), new BigDecimal("85.0"))), 90, new BigDecimal("17"), new BigDecimal("17.5"),
				new BigDecimal("20")));

		mockMvc.perform(get("/api/v1/platform/ia/consumo").param("mes", "2026-11").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.mes").value("2026-11"))
				.andExpect(jsonPath("$.clientes[0].estado").value("CERCA_DEL_CUPO"))
				.andExpect(jsonPath("$.clientes[0].costoOficialUsd").value(17.5))
				.andExpect(jsonPath("$.totales.consultas").value(90));
	}

	@Test
	void un_mes_mal_formado_es_400_y_quien_no_es_de_plataforma_es_403() throws Exception {
		mockMvc.perform(get("/api/v1/platform/ia/consumo").param("mes", "diciembre").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isBadRequest());

		willThrow(new AccessDeniedException("reservado a plataforma")).given(authorizationGuard).requirePlatformAdmin(false);
		mockMvc.perform(get("/api/v1/platform/ia/consumo").with(ApiActors.miembro(2L))).andExpect(status().isForbidden());
		verifyNoInteractions(consumo);
	}
}
