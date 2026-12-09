package com.akine.assistant.api;

import com.akine.assistant.application.ReporteConIa;
import com.akine.assistant.application.ReporteConIa.Filtros;
import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReporteConIaController.class)
@Import({ReporteConIaControllerTest.Seguridad.class, AsistenteApiActor.class})
@DisplayName("ReporteConIaController — contrato HTTP")
class ReporteConIaControllerTest {

	private static final String URL = "/api/v1/consultorios/3/asistente/reportes/interpretar";

	@TestConfiguration
	@EnableWebSecurity
	static class Seguridad {
		@Bean
		SecurityFilterChain cadena(HttpSecurity http) throws Exception {
			http.csrf(c -> c.disable()).authorizeHttpRequests(a -> a.anyRequest().permitAll());
			return http.build();
		}
	}

	private record Principal() implements AuthenticatedPrincipal {
		@Override
		public long accountId() {
			return 99L;
		}

		@Override
		public boolean platformAdmin() {
			return false;
		}

		@Override
		public Long organizationId() {
			return 7L;
		}

		@Override
		public Long consultorioId() {
			return 3L;
		}
	}

	@Autowired private MockMvc mockMvc;
	@MockitoBean private ReporteConIa reporteConIa;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@BeforeEach
	void setUp() {
		given(tenantContextHolder.current()).willReturn(Optional.of(new RequestTenantContext(
				99L, 7L, 3L, "ADMINISTRATIVO", TenantOperationalStatus.ACTIVA)));
	}

	@Test
	void texto_vacio_es_400() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"texto\":\"  \"}"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(reporteConIa);
	}

	@Test
	void texto_de_mas_de_300_caracteres_es_400() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
				.content("{\"texto\":\"" + "a".repeat(301) + "\"}"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(reporteConIa);
	}

	@Test
	void caso_feliz_devuelve_los_filtros() throws Exception {
		given(reporteConIa.interpretar(any(), eq(3L), eq("turnos de la semana"))).willReturn(new Filtros(
				"TURNOS", LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 9), "Turnos del 5 al 9."));

		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
				.content("{\"texto\":\"  turnos de la semana \"}")
				.with(authentication(new UsernamePasswordAuthenticationToken(new Principal(), "n/a", List.of()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reporte").value("TURNOS"))
				.andExpect(jsonPath("$.desde").value("2026-12-05"))
				.andExpect(jsonPath("$.hasta").value("2026-12-09"))
				.andExpect(jsonPath("$.entendido").value("Turnos del 5 al 9."));
	}
}
