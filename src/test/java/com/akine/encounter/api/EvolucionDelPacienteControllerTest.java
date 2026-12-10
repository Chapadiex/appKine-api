package com.akine.encounter.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.akine.encounter.application.EvolucionDelPacienteService;
import com.akine.encounter.application.EvolucionDelPacienteService.CasoResumido;
import com.akine.encounter.application.EvolucionDelPacienteService.ComparacionDeEpisodios;
import com.akine.encounter.application.EvolucionDelPacienteService.ResumenDeLaPersona;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Caso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Comparacion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Episodio;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.MedidaComparada;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.MedidaResumida;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.PuntoNumerado;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.akine.encounter.domain.exception.CasoNoAsignableException;
import com.akine.encounter.domain.exception.EvolucionDeshabilitadaException;
import com.akine.encounter.domain.exception.HistoriaNoAccesibleException;
import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/** La pestana Evolucion del paciente por HTTP: resumen de la persona y comparacion de episodios. */
@WebMvcTest(EvolucionDelPacienteController.class)
@Import({EvolucionDelCasoControllerTest.SliceSecurityConfig.class, EncounterApiActor.class,
		EncounterProblemHandler.class})
class EvolucionDelPacienteControllerTest {

	private static final String RESUMEN = "/api/v1/consultorios/7/historias/12/evolucion";
	private static final String COMPARACION = "/api/v1/consultorios/7/casos/41/evolucion/comparacion?con=17";
	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
	private static final Caso ACTUAL = new Caso(41L, 4, "ACTIVO", "Gonalgia",
			Instant.parse("2026-10-05T13:00:00Z"), null, null, "RODILLA", "DERECHA");
	private static final Caso ANTERIOR = new Caso(17L, 2, "CERRADO", "Gonalgia",
			Instant.parse("2025-03-01T13:00:00Z"), Instant.parse("2025-05-01T13:00:00Z"), "Alta");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private EvolucionDelPacienteService evolucion;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	@Test
	void resumenDevuelveLosCasosYPasaLaJustificacion() throws Exception {
		ResumenDeCaso resumen = new ResumenDeCaso(ACTUAL, "Rodilla derecha", "DERECHA", 13, 7, 3, 5L,
				List.of(new MedidaResumida("Flexion de rodilla", "grados", "DERECHA", new BigDecimal("95"),
						new BigDecimal("118"))), 17L);
		given(evolucion.resumen(any(), eq(7L), eq(12L), eq("Interconsulta"))).willReturn(
				new ResumenDeLaPersona(12L, List.of(new CasoResumido(resumen, "Ana Perez")), ZONA));

		mockMvc.perform(get(RESUMEN).header("X-Justificacion-Acceso", "Interconsulta").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.historiaClinicaId").value(12))
				.andExpect(jsonPath("$.casos[0].casoId").value(41))
				.andExpect(jsonPath("$.casos[0].problema").value("Rodilla derecha"))
				.andExpect(jsonPath("$.casos[0].zona").value("RODILLA"))
				.andExpect(jsonPath("$.casos[0].abiertoEn").value("2026-10-05"))
				.andExpect(jsonPath("$.casos[0].sesiones").value(13))
				.andExpect(jsonPath("$.casos[0].dolorFinal").value(3))
				.andExpect(jsonPath("$.casos[0].profesionalPrincipal").value("Ana Perez"))
				.andExpect(jsonPath("$.casos[0].medidas[0].inicial").value(95))
				.andExpect(jsonPath("$.casos[0].medidas[0].final").value(118))
				.andExpect(jsonPath("$.casos[0].comparableCon").value(17));
	}

	@Test
	void comparacionAlineaLosEpisodios() throws Exception {
		Comparacion comparacion = new Comparacion(
				new Episodio(ACTUAL, "Rodilla derecha", List.of(new PuntoNumerado(1, new BigDecimal("7")))),
				new Episodio(ANTERIOR, "Rodilla derecha", List.of(new PuntoNumerado(1, new BigDecimal("6")))),
				List.of(new MedidaComparada("Flexion de rodilla", "grados", "DERECHA",
						List.of(new PuntoNumerado(1, new BigDecimal("95"))),
						List.of(new PuntoNumerado(2, new BigDecimal("100"))))));
		given(evolucion.comparar(any(), eq(7L), eq(41L), eq(17L), eq(null)))
				.willReturn(new ComparacionDeEpisodios(comparacion, ZONA));

		mockMvc.perform(get(COMPARACION).with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.actual.casoId").value(41))
				.andExpect(jsonPath("$.anterior.cerradoEn").value("2025-05-01"))
				.andExpect(jsonPath("$.actual.dolor[0].valor").value(7))
				.andExpect(jsonPath("$.medidas[0].anterior[0].numero").value(2));
	}

	@Test
	void sinPermisoResponde403() throws Exception {
		given(evolucion.resumen(any(), eq(7L), eq(12L), eq(null)))
				.willThrow(new AccessDeniedException("sin hc:read"));

		mockMvc.perform(get(RESUMEN).with(miembro())).andExpect(status().isForbidden());
	}

	@Test
	void historiaOCasoInexistentesResponden404() throws Exception {
		given(evolucion.resumen(any(), eq(7L), eq(12L), eq(null)))
				.willThrow(new HistoriaNoAccesibleException(12L));
		given(evolucion.comparar(any(), eq(7L), eq(41L), eq(17L), eq(null)))
				.willThrow(new CasoNoAsignableException(17L, CasoNoAsignableException.Motivo.NO_ACCESIBLE));

		mockMvc.perform(get(RESUMEN).with(miembro())).andExpect(status().isNotFound());
		mockMvc.perform(get(COMPARACION).with(miembro())).andExpect(status().isNotFound());
	}

	@Test
	void conLaPestanaApagadaResponde404() throws Exception {
		given(evolucion.resumen(any(), eq(7L), eq(12L), eq(null)))
				.willThrow(new EvolucionDeshabilitadaException());
		given(evolucion.comparar(any(), eq(7L), eq(41L), eq(17L), eq(null)))
				.willThrow(new EvolucionDeshabilitadaException());

		mockMvc.perform(get(RESUMEN).with(miembro())).andExpect(status().isNotFound());
		mockMvc.perform(get(COMPARACION).with(miembro())).andExpect(status().isNotFound());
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
}
