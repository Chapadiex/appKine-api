package com.akine.portal.api;

import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.portal.application.ConfiguracionDelPortalService;
import com.akine.portal.application.ConfiguracionDelPortalView;
import org.junit.jupiter.api.BeforeEach;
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

import java.util.Set;

import static com.akine.portal.api.PortalSliceSoporte.ORG;
import static com.akine.portal.api.PortalSliceSoporte.autenticado;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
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

@WebMvcTest(ConfiguracionDelPortalController.class)
@Import({PortalSliceSoporte.class, PortalApiActor.class})
class ConfiguracionDelPortalControllerTest {

	private static final String URL = "/api/v1/organizations/7/portal";
	private static final String CUERPO = """
			{"habilitado":true,"invitarAlActivar":true,"anticipacionMinimaHoras":2,
			 "cancelacionHastaHoras":24,"maxTurnosFuturos":%d,"diasHaciaAdelante":30,
			 "ofertasReservables":[11,12],"version":0}""";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private ConfiguracionDelPortalService servicio;
	@MockitoBean private com.akine.portal.application.InvitacionEnBloqueService enBloque;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@BeforeEach
	void contexto() {
		PortalSliceSoporte.contexto(tenantContextHolder, "ORG_ADMIN");
	}

	@Test
	@DisplayName("leer devuelve la politica con sus ofertas ordenadas")
	void leer() throws Exception {
		given(servicio.leer(any(), eq(ORG))).willReturn(
				new ConfiguracionDelPortalView(ORG, 1, true, true, 2, 24, 3, 30, Set.of(12L, 11L)));

		mockMvc.perform(get(URL).with(autenticado()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.habilitado").value(true))
				.andExpect(jsonPath("$.ofertasReservables[0]").value(11))
				.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	@DisplayName("sin tenant:update es 403")
	void sin_permiso() throws Exception {
		willThrow(new AccessDeniedException("no")).given(servicio).leer(any(), anyLong());
		mockMvc.perform(get(URL).with(autenticado())).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("version vieja es 409 concurrent-modification")
	void version_vieja() throws Exception {
		willThrow(new OptimisticLockingFailureException("vieja"))
				.given(servicio).actualizar(any(), anyLong(), any(), anyLong());

		mockMvc.perform(put(URL).with(autenticado()).contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.formatted(3)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("concurrent-modification")));
	}

	@Test
	@DisplayName("tope de turnos en 0 es 400 y no llega al servicio")
	void tope_cero() throws Exception {
		mockMvc.perform(put(URL).with(autenticado()).contentType(MediaType.APPLICATION_JSON)
						.content(CUERPO.formatted(0)))
				.andExpect(status().isBadRequest());
		verify(servicio, never()).actualizar(any(), anyLong(), any(), anyLong());
	}
}
