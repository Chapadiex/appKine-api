package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ConsultorioEstadoFiltro;
import com.akine.organization.application.ConsultorioService;
import com.akine.organization.application.ConsultorioView;
import com.akine.organization.application.MembershipService;
import com.akine.organization.application.MembershipView;
import com.akine.organization.application.OrganizationService;
import com.akine.organization.application.OrganizationView;
import com.akine.organization.domain.OperationalStatus;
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
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la edicion de una organizacion desde la consola de plataforma (06/12/2026). */
@WebMvcTest(PlatformCentroDatosController.class)
@Import(ApiSliceSecurityConfig.class)
class PlatformCentroDatosControllerTest {

	private static final String RUTA = "/api/v1/platform/organizations/7";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private OrganizationService organizationService;
	@MockitoBean private ConsultorioService consultorioService;
	@MockitoBean private MembershipService membershipService;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	void lee_y_edita_los_datos_con_la_cuenta_de_plataforma() throws Exception {
		given(organizationService.find(7L)).willReturn(organizacion(3));
		mockMvc.perform(get(RUTA + "/datos").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.slug").value("centro-uno"));

		given(organizationService.update(7L, "Centro Dos", null, null, null, null, 3L, 1L))
				.willReturn(organizacion(4));
		mockMvc.perform(patch(RUTA + "/datos").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Centro Dos\",\"version\":3}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(4));
		verify(authorizationGuard, org.mockito.Mockito.times(2)).requirePlatformAdmin(true);
	}

	@Test
	void lista_y_edita_sedes_ordenadas_por_nombre() throws Exception {
		given(organizationService.consultorios(7L, ConsultorioEstadoFiltro.TODOS))
				.willReturn(List.of(sede(2, "Norte"), sede(1, "centro")));
		mockMvc.perform(get(RUTA + "/sedes").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("centro"))
				.andExpect(jsonPath("$[1].name").value("Norte"));

		given(consultorioService.updateDesdePlataforma(7L, 2L, "Sur", null, 0L, 1L))
				.willReturn(sede(2, "Sur"));
		mockMvc.perform(patch(RUTA + "/sedes/2").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Sur\",\"version\":0}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Sur"));
	}

	@Test
	void lista_administradores_y_sin_rol_de_plataforma_da_403() throws Exception {
		given(membershipService.administradoresParaPlataforma(7L)).willReturn(List.of(administrador()));
		mockMvc.perform(get(RUTA + "/administradores").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].accountEmail").value("ana@example.com"));

		willThrow(new AccessDeniedException("solo plataforma"))
				.given(authorizationGuard).requirePlatformAdmin(false);
		mockMvc.perform(get(RUTA + "/datos").with(ApiActors.miembro(1L)))
				.andExpect(status().isForbidden());
	}

	private static OrganizationView organizacion(long version) {
		return new OrganizationView(7L, "Centro Uno", "centro-uno", "America/Argentina/Cordoba",
				true, version, OperationalStatus.ACTIVA);
	}

	private static ConsultorioView sede(long id, String name) {
		return new ConsultorioView(id, 7L, name, "America/Argentina/Cordoba", 30,
				null, null, null, null, null, true, null, null, 0L);
	}

	private static MembershipView administrador() {
		return new MembershipView(10L, 7L, 3L, 20L, "ORG_ADMIN", "ACTIVA", false,
				Instant.parse("2026-01-15T13:45:00Z"), null, true, null, null,
				"Ana Perez", "ana@example.com");
	}
}
