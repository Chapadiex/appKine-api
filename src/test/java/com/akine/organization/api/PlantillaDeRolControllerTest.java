package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PlantillaDeRolService;
import com.akine.organization.application.PlantillaDeRolView;
import com.akine.organization.domain.PlantillaDePermisos;
import com.akine.organization.domain.RoleCode;
import com.akine.organization.domain.exception.PlantillaDeRolInvalidaException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la plantilla por rol; las reglas viven en el servicio y tienen sus tests. */
@WebMvcTest(PlantillaDeRolController.class)
@Import(ApiSliceSecurityConfig.class)
class PlantillaDeRolControllerTest {

	private static final String RUTA = "/api/v1/organizations/1/roles/ADMINISTRATIVO/plantilla";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PlantillaDeRolService servicio;

	@MockitoBean
	private AuthorizationGuard authorizationGuard;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	private static PlantillaDeRolView vista(boolean personalizada, long version) {
		RoleCode rol = RoleCode.ADMINISTRATIVO;
		return new PlantillaDeRolView(rol, personalizada, version, PlantillaDePermisos.itemsDe(rol).stream()
				.map(i -> new PlantillaDeRolView.Permiso(i.codigo().code(), i.grupo(), i.nombre(),
						PlantillaDePermisos.descripcion(rol, i), List.of(), true, true))
				.toList());
	}

	@Test
	@DisplayName("GET devuelve la plantilla con sus grupos y nombres")
	void ver() throws Exception {
		given(servicio.ver(1L, "ADMINISTRATIVO")).willReturn(vista(false, 0));

		mockMvc.perform(get(RUTA).with(ApiActors.miembro(7L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.rol").value("ADMINISTRATIVO"))
				.andExpect(jsonPath("$.personalizada").value(false))
				.andExpect(jsonPath("$.permisos[0].codigo").value("turno:read"))
				.andExpect(jsonPath("$.permisos[0].grupoNombre").value("Agenda y turnos"))
				.andExpect(jsonPath("$.permisos[0].seccionNombre").value("Agenda"));
	}

	@Test
	@DisplayName("PUT guarda con la version y el actor, y responde la version nueva")
	void guardar() throws Exception {
		given(servicio.guardar(eq(1L), eq("ADMINISTRATIVO"), any(), eq(0L), eq(7L))).willReturn(vista(true, 1));

		mockMvc.perform(put(RUTA).with(ApiActors.miembro(7L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"permisos\":[\"turno:read\"],\"version\":0}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.personalizada").value(true))
				.andExpect(jsonPath("$.version").value(1));

		verify(servicio).guardar(1L, "ADMINISTRATIVO", List.of("turno:read"), 0L, 7L);
	}

	@Test
	@DisplayName("Una seleccion invalida es 400 con la lista de problemas")
	void seleccion_invalida_es_400() throws Exception {
		given(servicio.guardar(anyLong(), any(), any(), anyLong(), anyLong()))
				.willThrow(new PlantillaDeRolInvalidaException(List.of("Falta el requisito")));

		mockMvc.perform(put(RUTA).with(ApiActors.miembro(7L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"permisos\":[\"turno:manage\"],\"version\":0}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.problemas[0]").value("Falta el requisito"));
	}

	@Test
	@DisplayName("Sin version es 400 y una version vieja es 409")
	void version() throws Exception {
		mockMvc.perform(put(RUTA).with(ApiActors.miembro(7L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"permisos\":[]}"))
				.andExpect(status().isBadRequest());

		given(servicio.guardar(anyLong(), any(), any(), anyLong(), anyLong()))
				.willThrow(new OptimisticLockingFailureException("vieja"));
		mockMvc.perform(put(RUTA).with(ApiActors.miembro(7L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"permisos\":[],\"version\":3}"))
				.andExpect(status().isConflict());
	}

	@Test
	@DisplayName("DELETE vuelve a la plantilla por defecto")
	void restablecer() throws Exception {
		given(servicio.restablecer(1L, "ADMINISTRATIVO", 7L)).willReturn(vista(false, 0));

		mockMvc.perform(delete(RUTA).with(ApiActors.miembro(7L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.personalizada").value(false));
	}
}
