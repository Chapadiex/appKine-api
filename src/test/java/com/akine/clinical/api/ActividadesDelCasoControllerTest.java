package com.akine.clinical.api;

import com.akine.clinical.application.ActividadDelCasoService;
import com.akine.clinical.application.ActividadDelCasoView;
import com.akine.clinical.domain.exception.ActividadDelCasoNotAccessibleException;
import com.akine.clinical.domain.exception.ActividadesDelCasoCompletasException;
import com.akine.clinical.domain.exception.CasoClinicoNotAccessibleException;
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
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Actividades del caso (0.239.0): la capa HTTP y sus codigos. */
@WebMvcTest(ActividadesDelCasoController.class)
@Import({ActividadesDelCasoControllerTest.SliceSecurityConfig.class, ClinicalApiActor.class,
		ClinicalProblemHandler.class})
class ActividadesDelCasoControllerTest {

	private static final String RUTA = "/api/v1/consultorios/7/casos/41/actividades";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ActividadDelCasoService actividades;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void listaLasActividades() throws Exception {
		given(actividades.listar(any(), eq(7L), eq(41L), eq(null))).willReturn(List.of(actividad()));

		mockMvc.perform(get(RUTA).with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].nombre").value("Subir escaleras"))
				.andExpect(jsonPath("$[0].orden").value(1));
	}

	@Test
	void registraCon201() throws Exception {
		given(actividades.crear(any(), eq(7L), eq(41L), eq("Subir escaleras"), eq("Guardia")))
				.willReturn(actividad());

		mockMvc.perform(post(RUTA).with(miembro()).header("X-Justificacion-Acceso", "Guardia")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"Subir escaleras\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(3));
	}

	@Test
	void nombreVacioOLargoEs400() throws Exception {
		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"  \"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"" + "x".repeat(81) + "\"}"))
				.andExpect(status().isBadRequest());
		verify(actividades, never()).crear(any(), anyLong(), anyLong(), any(), any());
	}

	@Test
	void laCuartaEs409() throws Exception {
		given(actividades.crear(any(), anyLong(), anyLong(), any(), any()))
				.willThrow(new ActividadesDelCasoCompletasException(41L, 3));

		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"Correr\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.maximo").value(3));
	}

	@Test
	void sinPermisoEs403() throws Exception {
		given(actividades.crear(any(), anyLong(), anyLong(), any(), any()))
				.willThrow(new AccessDeniedException("sin hc:write"));

		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"Correr\"}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void casoAjenoOActividadAjenaEs404() throws Exception {
		given(actividades.listar(any(), anyLong(), anyLong(), any()))
				.willThrow(new CasoClinicoNotAccessibleException(41L));
		willThrow(new ActividadDelCasoNotAccessibleException(8L))
				.given(actividades).sacar(any(), anyLong(), anyLong(), eq(8L), any());

		mockMvc.perform(get(RUTA).with(miembro())).andExpect(status().isNotFound());
		mockMvc.perform(delete(RUTA + "/8").with(miembro())).andExpect(status().isNotFound());
	}

	@Test
	void renombra() throws Exception {
		given(actividades.renombrar(any(), eq(7L), eq(41L), eq(3L), eq("Bajar escaleras"), eq(2L),
				eq(null))).willReturn(actividad());

		mockMvc.perform(put(RUTA + "/3").with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"nombre\":\"Bajar escaleras\",\"expectedVersion\":2}"))
				.andExpect(status().isOk());
	}

	private static ActividadDelCasoView actividad() {
		return new ActividadDelCasoView(3L, 41L, "Subir escaleras", 1, 11L,
				Instant.parse("2026-12-01T12:00:00Z"), 0L);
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
