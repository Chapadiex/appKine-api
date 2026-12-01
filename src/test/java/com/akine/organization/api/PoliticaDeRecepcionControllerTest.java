package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PoliticaDeRecepcionService;
import com.akine.organization.application.PoliticaDeRecepcionView;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.spi.ModoCobroPrevio;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Capa HTTP del cobro previo por centro: leer alcanza con ser miembro, cambiar exige editar la
 * organizacion, y la version vieja es 409.
 */
@WebMvcTest(PoliticaDeRecepcionController.class)
@Import(ApiSliceSecurityConfig.class)
class PoliticaDeRecepcionControllerTest {

	private static final String URL = "/api/v1/organizations/7/recepcion";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PoliticaDeRecepcionService servicio;

	@MockitoBean
	private AuthorizationGuard authorizationGuard;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("Leer alcanza con ser miembro y trae el modo con su version")
	void lectura_para_cualquier_miembro() throws Exception {
		given(servicio.ver(7L)).willReturn(new PoliticaDeRecepcionView(7L, 2L, ModoCobroPrevio.AVISO));

		mockMvc.perform(get(URL).with(ApiActors.miembro(42L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.organizationId").value(7))
				.andExpect(jsonPath("$.version").value(2))
				.andExpect(jsonPath("$.cobroPrevio").value("AVISO"));

		verify(authorizationGuard).requireMember(eq(42L), eq(7L), any(), anyBoolean());
	}

	@Test
	@DisplayName("Otro tenant responde 404 y no se lee nada")
	void otro_tenant_es_404() throws Exception {
		willThrow(new OrganizationNotFoundException(7L))
				.given(authorizationGuard).requireMember(anyLong(), anyLong(), any(), anyBoolean());

		mockMvc.perform(get(URL).with(ApiActors.miembro(42L))).andExpect(status().isNotFound());
		verify(servicio, never()).ver(anyLong());
	}

	@Test
	@DisplayName("Cambiar pasa el modo, la version y el actor")
	void actualizar_con_version_y_actor() throws Exception {
		given(servicio.actualizar(7L, ModoCobroPrevio.OBLIGATORIO, 2L, 42L))
				.willReturn(new PoliticaDeRecepcionView(7L, 3L, ModoCobroPrevio.OBLIGATORIO));

		mockMvc.perform(put(URL).with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"cobroPrevio":"OBLIGATORIO","version":2}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(3))
				.andExpect(jsonPath("$.cobroPrevio").value("OBLIGATORIO"));

		verify(authorizationGuard).requireOrgDataEditor(eq(42L), eq(7L), any(), anyBoolean());
	}

	@Test
	@DisplayName("Sin modo o sin version es 400 y no se guarda")
	void actualizar_incompleto_es_400() throws Exception {
		mockMvc.perform(put(URL).with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"cobroPrevio":"AVISO"}"""))
				.andExpect(status().isBadRequest());

		verify(servicio, never()).actualizar(anyLong(), any(), anyLong(), any());
	}

	@Test
	@DisplayName("Quien no edita la organizacion no cambia el cobro previo")
	void cambiar_exige_editor() throws Exception {
		willThrow(new AccessDeniedException("no"))
				.given(authorizationGuard).requireOrgDataEditor(anyLong(), anyLong(), any(), anyBoolean());

		mockMvc.perform(put(URL).with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"cobroPrevio":"AVISO","version":0}"""))
				.andExpect(status().isForbidden());

		verify(servicio, never()).actualizar(anyLong(), any(), anyLong(), any());
	}

	@Test
	@DisplayName("La version vieja es 409 concurrent-modification")
	void version_vieja_es_409() throws Exception {
		willThrow(new OptimisticLockingFailureException("cambio"))
				.given(servicio).actualizar(anyLong(), any(), anyLong(), any());

		mockMvc.perform(put(URL).with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"cobroPrevio":"AVISO","version":0}"""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("concurrent-modification")));
	}
}
