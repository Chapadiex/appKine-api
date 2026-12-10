package com.akine.encounter.api;

import com.akine.encounter.application.ActividadDeSesionView;
import com.akine.encounter.application.ActividadesDeSesionService;
import com.akine.encounter.domain.ActividadEnmendada;
import com.akine.encounter.domain.exception.ActividadNoEsDelCasoDeLaSesionException;
import com.akine.encounter.domain.exception.SesionCerradaException;
import com.akine.encounter.domain.exception.SesionNotAccessibleException;
import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Valores de las actividades en la sesion (0.239.0): la capa HTTP y sus codigos. */
@WebMvcTest(SesionActividadController.class)
@Import({SesionActividadControllerTest.SliceSecurityConfig.class, EncounterApiActor.class,
		EncounterProblemHandler.class})
class SesionActividadControllerTest {

	private static final String RUTA = "/api/v1/consultorios/7/sesiones/120/actividades";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ActividadesDeSesionService actividades;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void fijaLosValoresYDevuelveComoQuedaron() throws Exception {
		given(actividades.registrar(any(), eq(7L), eq(120L),
				eq(List.of(new ActividadEnmendada(3L, 6), new ActividadEnmendada(4L, 0)))))
				.willReturn(List.of(new ActividadDeSesionView(3L, "Subir escaleras", 1, 6,
						Instant.parse("2026-12-01T12:00:00Z"), 11L)));

		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"valores":[{"actividadId":3,"valor":6},{"actividadId":4,"valor":0}]}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].actividadId").value(3))
				.andExpect(jsonPath("$[0].valor").value(6))
				.andExpect(jsonPath("$[0].nombre").value("Subir escaleras"));
	}

	@Test
	void valorFueraDeRangoEs400() throws Exception {
		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"valores\":[{\"actividadId\":3,\"valor\":11}]}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"valores\":[{\"actividadId\":3,\"valor\":-1}]}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest());
		verify(actividades, never()).registrar(any(), anyLong(), anyLong(), any());
	}

	@Test
	void sinPermisoEs403() throws Exception {
		given(actividades.listar(any(), eq(7L), eq(120L)))
				.willThrow(new AccessDeniedException("sin sesion:register"));

		mockMvc.perform(get(RUTA).with(miembro())).andExpect(status().isForbidden());
	}

	@Test
	void sesionAjenaOActividadDeOtroCasoEs404() throws Exception {
		given(actividades.listar(any(), eq(7L), eq(120L)))
				.willThrow(new SesionNotAccessibleException(120L));
		given(actividades.registrar(any(), anyLong(), anyLong(), any()))
				.willThrow(new ActividadNoEsDelCasoDeLaSesionException(99L));

		mockMvc.perform(get(RUTA).with(miembro())).andExpect(status().isNotFound());
		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"valores\":[{\"actividadId\":99,\"valor\":5}]}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith(
						"actividad-del-caso-no-accesible")));
	}

	@Test
	void sesionCerradaEs409() throws Exception {
		given(actividades.registrar(any(), anyLong(), anyLong(), any()))
				.willThrow(new SesionCerradaException(120L));

		mockMvc.perform(put(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"valores\":[]}"))
				.andExpect(status().isConflict());
	}

	private static RequestPostProcessor miembro() {
		return authentication(new UsernamePasswordAuthenticationToken(new Principal(), "n/a", List.of()));
	}

	private record Principal() implements AuthenticatedPrincipal {

		@Override
		public long accountId() {
			return 11L;
		}

		@Override
		public boolean platformAdmin() {
			return false;
		}

		@Override
		public Long organizationId() {
			return null;
		}

		@Override
		public Long consultorioId() {
			return null;
		}
	}

	/** Cadena minima para el slice: {@code permitAll}, la autorizacion la decide el servicio. */
	@TestConfiguration
	@EnableWebSecurity
	static class SliceSecurityConfig {

		@Bean
		SecurityFilterChain sliceSecurityFilterChain(HttpSecurity http) throws Exception {
			http
					.csrf(AbstractHttpConfigurer::disable)
					.sessionManagement(session -> session
							.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
					.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
			return http.build();
		}
	}
}
