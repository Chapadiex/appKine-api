package com.akine.clinical.api;

import com.akine.clinical.application.MetaDelCasoService;
import com.akine.clinical.application.MetaDelCasoView;
import com.akine.clinical.domain.exception.CasoClinicoNotAccessibleException;
import com.akine.clinical.domain.exception.MetaDelCasoDuplicadaException;
import com.akine.clinical.domain.exception.MetaDelCasoNotAccessibleException;
import com.akine.clinical.spi.LadoDeLaMedida;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

/** Metas del caso (0.239.0): la capa HTTP, sus codigos y la justificacion que pasa al servicio. */
@WebMvcTest(MetasDelCasoController.class)
@Import({MetasDelCasoControllerTest.SliceSecurityConfig.class, ClinicalApiActor.class,
		ClinicalProblemHandler.class})
class MetasDelCasoControllerTest {

	private static final String RUTA = "/api/v1/consultorios/7/casos/41/metas";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private MetaDelCasoService metas;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void listaLasMetasVivasYPasaLaJustificacion() throws Exception {
		given(metas.listar(any(), eq(7L), eq(41L), eq("Interconsulta"))).willReturn(List.of(meta()));

		mockMvc.perform(get(RUTA).header("X-Justificacion-Acceso", "Interconsulta").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(5))
				.andExpect(jsonPath("$[0].definicionNombre").value("Flexión de rodilla"))
				.andExpect(jsonPath("$[0].lateralidad").value("DERECHA"))
				.andExpect(jsonPath("$[0].valor").value(120))
				.andExpect(jsonPath("$[0].fechaObjetivo").value("2027-01-15"));
	}

	@Test
	void registraLaMetaCon201() throws Exception {
		given(metas.crear(any(), eq(7L), eq(41L), eq(12L), eq(LadoDeLaMedida.DERECHA),
				any(BigDecimal.class), eq(LocalDate.of(2027, 1, 15)), eq(null))).willReturn(meta());

		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"definicionId":12,"lateralidad":"DERECHA","valor":120,
								 "fechaObjetivo":"2027-01-15"}"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(5));
	}

	@Test
	void sinValorEs400YNoLlegaAlServicio() throws Exception {
		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"definicionId\":12}"))
				.andExpect(status().isBadRequest());
		verify(metas, never()).crear(any(), anyLong(), anyLong(), anyLong(), any(), any(), any(), any());
	}

	@Test
	void sinPermisoEs403() throws Exception {
		given(metas.listar(any(), eq(7L), eq(41L), eq(null)))
				.willThrow(new AccessDeniedException("sin hc:read"));

		mockMvc.perform(get(RUTA).with(miembro())).andExpect(status().isForbidden());
	}

	@Test
	void casoAjenoEs404() throws Exception {
		given(metas.listar(any(), eq(7L), eq(41L), eq(null)))
				.willThrow(new CasoClinicoNotAccessibleException(41L));

		mockMvc.perform(get(RUTA).with(miembro())).andExpect(status().isNotFound());
	}

	@Test
	void metaRepetidaEs409ConLaExistente() throws Exception {
		given(metas.crear(any(), anyLong(), anyLong(), anyLong(), any(), any(), any(), any()))
				.willThrow(new MetaDelCasoDuplicadaException(5L));

		mockMvc.perform(post(RUTA).with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"definicionId\":12,\"valor\":100}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.metaExistenteId").value(5));
	}

	@Test
	void editaYSaca() throws Exception {
		given(metas.editar(any(), eq(7L), eq(41L), eq(5L), any(BigDecimal.class), eq(null), eq(0L),
				eq(null))).willReturn(meta());

		mockMvc.perform(put(RUTA + "/5").with(miembro()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"valor\":110,\"expectedVersion\":0}"))
				.andExpect(status().isOk());
		mockMvc.perform(delete(RUTA + "/5").with(miembro())).andExpect(status().isNoContent());
		verify(metas).sacar(any(), eq(7L), eq(41L), eq(5L), eq(null));
	}

	@Test
	void metaQueNoExisteEs404() throws Exception {
		willThrow(new MetaDelCasoNotAccessibleException(9L))
				.given(metas).sacar(any(), anyLong(), anyLong(), eq(9L), any());

		mockMvc.perform(delete(RUTA + "/9").with(miembro())).andExpect(status().isNotFound());
	}

	private static MetaDelCasoView meta() {
		return new MetaDelCasoView(5L, 41L, 12L, "GONIO_RODILLA_FLEX", "Flexión de rodilla", "°",
				LadoDeLaMedida.DERECHA, new BigDecimal("120"), LocalDate.of(2027, 1, 15), 11L,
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
