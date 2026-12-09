package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IaDePlataformaService;
import com.akine.organization.application.IaDePlataformaService.Vista;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la IA integrada en la consola de plataforma: solo el administrador de plataforma. */
@WebMvcTest(PlatformIaController.class)
@Import(ApiSliceSecurityConfig.class)
class PlatformIaControllerTest {

	private static final String RUTA = "/api/v1/platform/organizations/7/ia";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private IaDePlataformaService servicio;

	@MockitoBean
	private com.akine.organization.application.IaConsumoService consumo;

	@MockitoBean
	private AuthorizationGuard authorizationGuard;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("El admin de plataforma lee la nivelIa; con IA propia no viaja nada de la clave")
	void plataforma_lee_solo_la_modalidad() throws Exception {
		given(servicio.ver(7L, 1L)).willReturn(
				new Vista(NivelIa.PROPIA, null, null, null, null, null, null, false, List.of()));

		mockMvc.perform(get(RUTA).with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nivelIa").value("PROPIA"))
				.andExpect(jsonPath("$.clave").doesNotExist())
				.andExpect(jsonPath("$.modelo").doesNotExist())
				.andExpect(jsonPath("$.estado").doesNotExist());

		verify(authorizationGuard).requirePlatformAdmin(true);
	}

	@Test
	@DisplayName("Un ORG_ADMIN o cualquier miembro recibe 403 en todas las operaciones y el servicio no se toca")
	void sin_rol_de_plataforma_es_403() throws Exception {
		willThrow(new AccessDeniedException("reservado a plataforma")).given(authorizationGuard)
				.requirePlatformAdmin(false);
		String clave = "{\"clave\":\"sk-ant-api03-sinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyz\"}";

		mockMvc.perform(get(RUTA).with(ApiActors.miembro(2L))).andExpect(status().isForbidden());
		mockMvc.perform(put(RUTA + "/clave").contentType(MediaType.APPLICATION_JSON).content(clave)
				.with(ApiActors.miembro(2L))).andExpect(status().isForbidden());
		mockMvc.perform(post(RUTA + "/clave/prueba").with(ApiActors.miembro(2L))).andExpect(status().isForbidden());
		mockMvc.perform(put(RUTA + "/modelo").contentType(MediaType.APPLICATION_JSON)
				.content("{\"modelo\":\"claude-haiku-5-5\"}").with(ApiActors.miembro(2L)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post(RUTA + "/workspace").contentType(MediaType.APPLICATION_JSON).content("{}")
				.with(ApiActors.miembro(2L))).andExpect(status().isForbidden());

		verifyNoInteractions(servicio);
	}

	@Test
	@DisplayName("Cargar la clave valida el cuerpo y la entrega al servicio sin devolverla")
	void cargar_clave_no_la_devuelve() throws Exception {
		String clave = "sk-ant-api03-sinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyz";
		given(servicio.cargarClave(anyLong(), anyLong(), anyString())).willReturn(
				new Vista(NivelIa.INTEGRADA, IaDePlataformaService.Estado.ACTIVA, null,
						new IaDePlataformaService.Clave("wxyz", java.time.Instant.parse("2026-12-07T10:00:00Z"), true),
						"claude-sonnet-5-5", null, null, true, List.of("claude-sonnet-5-5")));

		mockMvc.perform(put(RUTA + "/clave").contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + clave + "\"}").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("ACTIVA"))
				.andExpect(jsonPath("$.clave.ultimos4").value("wxyz"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
						.string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(clave))));

		verify(servicio).cargarClave(7L, 1L, clave);
		mockMvc.perform(put(RUTA + "/clave").contentType(MediaType.APPLICATION_JSON).content("{\"clave\":\"\"}")
				.with(ApiActors.platformAdmin(1L))).andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("Crear el workspace sin cuerpo se acepta (Admin API) y se le pasa vacio al servicio")
	void workspace_sin_cuerpo() throws Exception {
		given(servicio.registrarWorkspace(7L, 1L, null, null)).willReturn(
				new Vista(NivelIa.INTEGRADA, IaDePlataformaService.Estado.FALTA_CLAVE, null, null, "claude-sonnet-5-5",
						null, null, true, List.of()));

		mockMvc.perform(post(RUTA + "/workspace").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("FALTA_CLAVE"));

		verify(servicio).registrarWorkspace(7L, 1L, null, null);
		verify(servicio, org.mockito.Mockito.never()).ver(anyLong(), anyLong());
	}

	@Test
	@DisplayName("Fijar el cupo: solo plataforma, el cupo tiene que ser positivo y devuelve el mes en curso")
	void fijar_cupo() throws Exception {
		var mes = new com.akine.organization.application.IaConsumoService.ConsumoDelMes(java.time.YearMonth.of(2026, 12), 4,
				new java.math.BigDecimal("3"), false, null, new java.math.BigDecimal("30.00"), null,
				new java.math.BigDecimal("10.0"), false, false, 40L, null);
		given(consumo.fijarCupo(7L, 1L, new java.math.BigDecimal("30"))).willReturn(mes);

		mockMvc.perform(put(RUTA + "/cupo").with(ApiActors.platformAdmin(1L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"cupoUsd\":30}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cupoUsd").value(30.00))
				.andExpect(jsonPath("$.consultasRestantesEstimadas").value(40));

		mockMvc.perform(put(RUTA + "/cupo").with(ApiActors.platformAdmin(1L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"cupoUsd\":0}"))
				.andExpect(status().isBadRequest());
		verify(authorizationGuard, org.mockito.Mockito.atLeastOnce()).requirePlatformAdmin(true);
	}

	@Test
	@DisplayName("El historial responde paginado y sin el rol de plataforma es 403")
	void historial() throws Exception {
		given(consumo.historial(7L, 0, 12)).willReturn(new com.akine.organization.application.IaConsumoService.PaginaDeHistorial(
				List.of(), 0, 12, 0));

		mockMvc.perform(get(RUTA + "/historial").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		willThrow(new AccessDeniedException("reservado a plataforma")).given(authorizationGuard).requirePlatformAdmin(false);
		mockMvc.perform(get(RUTA + "/historial").with(ApiActors.miembro(2L)))
				.andExpect(status().isForbidden());
	}
}
