package com.akine.contracting.api;

import com.akine.contracting.application.CoberturaViews.FinanciadorView;
import com.akine.contracting.application.CoberturaViews.PlanView;
import com.akine.contracting.application.CoberturaViews.PracticaView;
import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.application.CoberturaViews.SimulacionView;
import com.akine.contracting.application.CoberturasService;
import com.akine.contracting.application.OperatingActor;
import com.akine.contracting.domain.exception.ReglaCoberturaNotAccessibleException;
import com.akine.contracting.domain.exception.ReglaCoberturaSolapadaException;
import com.akine.contracting.spi.TipoDeCobertura;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CoberturaController.class)
@Import({ContractingApiSliceSecurityConfig.class, ContractingProblemHandler.class})
@DisplayName("API de coberturas")
class CoberturaControllerTest {

	private static final String TIPO = "https://akine.app/problems/";
	private static final String REGLAS = "/api/v1/financiadores/31/reglas-de-cobertura";
	private static final LocalDate ENERO = LocalDate.of(2026, 1, 1);
	private static final String REGLA_GENERAL = """
			{"servicioId": 7, "tipo": "PORCENTAJE", "valor": 80, "vigenciaDesde": "2026-01-01"}""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CoberturasService coberturas;

	@MockitoBean
	private ContractingApiActor apiActor;

	@BeforeEach
	void setUp() {
		given(apiActor.current()).willReturn(new OperatingActor(1L, false, 7L, 20L));
	}

	@Test
	@DisplayName("las obras sociales viajan con sus planes y la cantidad de reglas")
	void financiadores() throws Exception {
		given(coberturas.financiadores(any())).willReturn(List.of(new FinanciadorView(
				31L, "OSDE", "PREPAGA", List.of(new PlanView(88L, "210", true)), 4)));

		mockMvc.perform(get("/api/v1/coberturas/financiadores"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].nombre").value("OSDE"))
				.andExpect(jsonPath("$[0].planes[0].conExcepcion").value(true))
				.andExpect(jsonPath("$[0].reglas").value(4));
	}

	@Test
	@DisplayName("cada practica trae arancel, porcentaje, monto, coseguro y la regla aplicada")
	void practicas() throws Exception {
		given(coberturas.practicas(any(), eq(31L), eq(88L), eq(20L), isNull()))
				.willReturn(List.of(practica(regla(501L, 0L))));

		mockMvc.perform(get("/api/v1/coberturas/practicas")
						.param("financiadorId", "31").param("planId", "88").param("consultorioId", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].arancel").value(30000.00))
				.andExpect(jsonPath("$[0].porcentajeFinanciador").value(50.00))
				.andExpect(jsonPath("$[0].coseguro").value(15000.00))
				.andExpect(jsonPath("$[0].reglaAplicada").value("Excepción plan 210"))
				.andExpect(jsonPath("$[0].regla.id").value(501))
				.andExpect(jsonPath("$[0].regla.vigenciaDesde").value("2026-01-01"));
	}

	@Test
	@DisplayName("sin obra social la practica viaja sin regla")
	void particular() throws Exception {
		given(coberturas.practicas(any(), isNull(), isNull(), isNull(), isNull()))
				.willReturn(List.of(practica(null)));

		mockMvc.perform(get("/api/v1/coberturas/practicas"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].regla").doesNotExist());
	}

	@Test
	@DisplayName("definir el arancel devuelve la practica")
	void definir_arancel() throws Exception {
		given(coberturas.definirArancel(any(), eq(412L), isNull(), any(), eq(0L)))
				.willReturn(practica(null));

		mockMvc.perform(put("/api/v1/coberturas/practicas/412/arancel")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"arancel": 30000, "expectedVersion": 0}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.practicaId").value(412));
	}

	@Test
	@DisplayName("un arancel negativo es 400 y nombra el campo")
	void arancel_negativo() throws Exception {
		mockMvc.perform(put("/api/v1/coberturas/practicas/412/arancel")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"arancel": -1}"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("el listado de reglas publica lo especifico y la vigencia")
	void listar_reglas() throws Exception {
		given(coberturas.reglas(any(), eq(31L))).willReturn(List.of(regla(501L, 3L)));

		mockMvc.perform(get(REGLAS))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].planNombre").value("210"))
				.andExpect(jsonPath("$[0].tipo").value("MONTO"))
				.andExpect(jsonPath("$[0].vigente").value(true))
				.andExpect(jsonPath("$[0].version").value(3));
	}

	@Test
	@DisplayName("el alta devuelve 201 con Location")
	void alta() throws Exception {
		given(coberturas.crearRegla(any(), eq(31L), any())).willReturn(regla(501L, 0L));

		mockMvc.perform(post(REGLAS).contentType(MediaType.APPLICATION_JSON).content(REGLA_GENERAL))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", REGLAS + "/501"))
				.andExpect(jsonPath("$.id").value(501));
	}

	@Test
	@DisplayName("una regla igual con vigencia superpuesta es 409 regla-cobertura-solapada")
	void solapada() throws Exception {
		given(coberturas.crearRegla(any(), anyLong(), any()))
				.willThrow(new ReglaCoberturaSolapadaException(501L, "2026-01-01 a sin fin previsto"));

		mockMvc.perform(post(REGLAS).contentType(MediaType.APPLICATION_JSON).content(REGLA_GENERAL))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(TIPO + "regla-cobertura-solapada"))
				.andExpect(jsonPath("$.reglaExistenteId").value(501));
	}

	@Test
	@DisplayName("sin servicio o sin tipo el alta es 400")
	void alta_incompleta() throws Exception {
		mockMvc.perform(post(REGLAS).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"vigenciaDesde": "2026-01-01"}"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("lo que el servicio rechaza por incoherente es 400 con el motivo")
	void plan_de_otra_obra_social() throws Exception {
		given(coberturas.crearRegla(any(), anyLong(), any()))
				.willThrow(new IllegalArgumentException("El plan no pertenece a esa obra social"));

		mockMvc.perform(post(REGLAS).contentType(MediaType.APPLICATION_JSON).content(REGLA_GENERAL))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("El plan no pertenece a esa obra social"));
	}

	@Test
	@DisplayName("editar exige la version y una regla ajena es 404")
	void editar() throws Exception {
		mockMvc.perform(put(REGLAS + "/501").contentType(MediaType.APPLICATION_JSON)
						.content(REGLA_GENERAL))
				.andExpect(status().isBadRequest());

		String conVersion = REGLA_GENERAL.replace("}", ", \"expectedVersion\": 3}");
		given(coberturas.editarRegla(any(), eq(31L), eq(501L), any(), eq(3L)))
				.willReturn(regla(501L, 4L));
		mockMvc.perform(put(REGLAS + "/501").contentType(MediaType.APPLICATION_JSON)
						.content(conVersion))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(4));

		given(coberturas.editarRegla(any(), eq(31L), eq(999L), any(), anyLong()))
				.willThrow(new ReglaCoberturaNotAccessibleException(999L));
		mockMvc.perform(put(REGLAS + "/999").contentType(MediaType.APPLICATION_JSON)
						.content(conVersion))
				.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("la vista previa devuelve la frase y el ejemplo")
	void simular() throws Exception {
		given(coberturas.simular(any(), eq(31L), any())).willReturn(new SimulacionView(
				"OSDE (todos los planes) paga el 80% del arancel en todas las prácticas de Kinesiología.",
				411L, "Sesión de kinesiología", new BigDecimal("20000.00"),
				new BigDecimal("16000.00"), new BigDecimal("4000.00"), false));

		mockMvc.perform(post(REGLAS + "/simular").contentType(MediaType.APPLICATION_JSON)
						.content(REGLA_GENERAL))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.coseguro").value(4000.00))
				.andExpect(jsonPath("$.superaElArancel").value(false));
	}

	private static ReglaView regla(long id, long version) {
		return new ReglaView(id, 31L, 88L, "210", 7L, "Kinesiología y rehabilitación", 412L,
				"Hidrokinesia", null, null, TipoDeCobertura.MONTO, new BigDecimal("15000.00"),
				ENERO, null, true, version);
	}

	private static PracticaView practica(ReglaView regla) {
		return new PracticaView(412L, "KIN-03", "Hidrokinesia", false, 7L,
				"Kinesiología y rehabilitación", new BigDecimal("30000.00"), "ARS", 0L,
				new BigDecimal("50.00"), new BigDecimal("15000.00"), new BigDecimal("15000.00"),
				regla == null ? "PARTICULAR" : "EXCEPCION",
				regla == null ? "Particular" : "Excepción plan 210", regla);
	}
}
