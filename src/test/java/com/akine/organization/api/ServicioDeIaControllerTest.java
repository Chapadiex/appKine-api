package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ServicioDeIaService;
import com.akine.organization.application.ServicioDeIaService.ClaveDelCentro;
import com.akine.organization.application.ServicioDeIaService.Estado;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.ClaveNoVerificadaException;
import com.akine.organization.domain.exception.DemasiadasVerificacionesException;
import com.akine.organization.domain.exception.IaModalidadNoPermiteClaveException;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP del servicio de IA del centro (docs/diseno/AKINE-ia-con-key-propia.md). */
@WebMvcTest(ServicioDeIaController.class)
@Import(ApiSliceSecurityConfig.class)
class ServicioDeIaControllerTest {

	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";
	private static final String BASE = "/api/v1/organizations/7/ia/servicio";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ServicioDeIaService servicio;

	@MockitoBean
	private AuthorizationGuard authorizationGuard;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void un_miembro_lee_la_modalidad_y_un_centro_con_ia_incluida_no_recibe_ningun_dato_de_clave() throws Exception {
		given(servicio.ver(7L, 3L)).willReturn(new Estado(NivelIa.INTEGRADA, null, null));

		mockMvc.perform(get(BASE).with(ApiActors.miembro(3L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nivelIa").value("INTEGRADA"))
				.andExpect(jsonPath("$.clave").doesNotExist())
				.andExpect(jsonPath("$.modelo").doesNotExist());

		verify(authorizationGuard).requireMember(eq(3L), eq(7L), org.mockito.ArgumentMatchers.isNull(), eq(false));
	}

	@Test
	void con_cuenta_propia_el_admin_ve_los_ultimos_cuatro_quien_y_cuando_pero_nunca_la_clave() throws Exception {
		given(servicio.ver(7L, 3L)).willReturn(new Estado(NivelIa.PROPIA,
				new ClaveDelCentro("W9xY", true, "Ana Admin", Instant.parse("2026-12-07T10:00:00Z")), "claude-sonnet-5-5"));

		mockMvc.perform(get(BASE).with(ApiActors.miembro(3L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nivelIa").value("PROPIA"))
				.andExpect(jsonPath("$.modelo").value("claude-sonnet-5-5"))
				.andExpect(jsonPath("$.clave.ultimos4").value("W9xY"))
				.andExpect(jsonPath("$.clave.utilizable").value(true))
				.andExpect(jsonPath("$.clave.cargadaPor").value("Ana Admin"));
	}

	@Test
	void cargar_la_clave_no_la_devuelve_ni_en_la_respuesta() throws Exception {
		given(servicio.cargarClave(7L, 3L, CLAVE)).willReturn(new Estado(NivelIa.PROPIA,
				new ClaveDelCentro("W9xY", true, null, Instant.now()), "claude-sonnet-5-5"));

		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(CLAVE))))
				.andExpect(jsonPath("$.clave.ultimos4").value("W9xY"));

		verify(authorizationGuard).requireOrgDataEditor(eq(3L), eq(7L), org.mockito.ArgumentMatchers.isNull(), eq(false));
	}

	@Test
	void fuera_de_cuenta_propia_cargar_borrar_y_probar_la_clave_responden_409_ia_modalidad_no_permite_clave() throws Exception {
		given(servicio.cargarClave(anyLong(), anyLong(), anyString()))
				.willThrow(new IaModalidadNoPermiteClaveException(NivelIa.INTEGRADA));
		given(servicio.borrarClave(anyLong(), anyLong())).willThrow(new IaModalidadNoPermiteClaveException(NivelIa.NINGUNA));
		given(servicio.probar(anyLong())).willThrow(new IaModalidadNoPermiteClaveException(NivelIa.INTEGRADA));

		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/ia-modalidad-no-permite-clave"))
				.andExpect(jsonPath("$.nivelIa").value("INTEGRADA"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(CLAVE))));
		mockMvc.perform(delete(BASE + "/clave").with(ApiActors.miembro(3L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/ia-modalidad-no-permite-clave"))
				.andExpect(jsonPath("$.nivelIa").value("NINGUNA"));
		mockMvc.perform(post(BASE + "/clave/prueba").with(ApiActors.miembro(3L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/ia-modalidad-no-permite-clave"));
	}

	@Test
	void los_errores_de_la_clave_conservan_sus_codigos() throws Exception {
		willThrow(new ClaveDeAnthropicInvalidaException("Anthropic no la reconoce")).given(servicio).cargarClave(7L, 3L, CLAVE);
		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/validation-error"));

		willThrow(new ClaveNoVerificadaException("sin respuesta")).given(servicio).cargarClave(7L, 3L, CLAVE);
		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/clave-no-verificada"));

		willThrow(new DemasiadasVerificacionesException()).given(servicio).cargarClave(7L, 3L, CLAVE);
		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/rate-limited"));

		willThrow(new ClaveDeIaNoCargadaException()).given(servicio).probar(7L);
		mockMvc.perform(post(BASE + "/clave/prueba").with(ApiActors.miembro(3L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/conflict"));
	}

	@Test
	void sin_tenant_update_no_se_cambia_la_clave_y_ni_se_toca_el_servicio() throws Exception {
		willThrow(new AccessDeniedException("sin tenant:update")).given(authorizationGuard)
				.requireOrgDataEditor(anyLong(), anyLong(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());

		mockMvc.perform(put(BASE + "/clave").with(ApiActors.miembro(3L)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"clave\":\"" + CLAVE + "\"}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete(BASE + "/clave").with(ApiActors.miembro(3L))).andExpect(status().isForbidden());
		mockMvc.perform(post(BASE + "/clave/prueba").with(ApiActors.miembro(3L))).andExpect(status().isForbidden());

		verifyNoInteractions(servicio);
	}
}
