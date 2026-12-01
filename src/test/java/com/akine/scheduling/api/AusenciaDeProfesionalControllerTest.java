package com.akine.scheduling.api;

import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.scheduling.application.AvisoAlPaciente;
import com.akine.scheduling.application.PoliticaDeAgendaService;
import com.akine.scheduling.application.PoliticaDeAgendaService.PoliticaDeAgendaView;
import com.akine.scheduling.application.ReasignacionEnLoteService;
import com.akine.scheduling.application.ReasignacionEnLoteService.ResultadoDeItem;
import com.akine.scheduling.domain.exception.SobreturnoTopeAlcanzadoException;
import com.akine.testsupport.SliceDeController;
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

import static com.akine.testsupport.SliceDeController.miembro;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lo que el JSON publica de la reasignacion en lote y de la politica de agenda (RQ-CAL-01, 02 y 04). Las
 * reglas viven en los servicios; aca se prueba el borde HTTP: cuentas, aviso, validacion y tipos de error.
 */
@WebMvcTest(AusenciaDeProfesionalController.class)
@Import({SliceDeController.Seguridad.class, SchedulingApiActor.class})
class AusenciaDeProfesionalControllerTest {

	private static final String SEDE = "/api/v1/consultorios/7";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private ReasignacionEnLoteService reasignacion;
	@MockitoBean private PoliticaDeAgendaService politica;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("la reasignacion cuenta reasignados, sin lugar y rechazados, y publica el aviso con el telefono")
	void reasignacion_por_el_json() throws Exception {
		given(reasignacion.reasignar(any(), eq(7L), any(), eq(List.of(72L, 73L)), eq("Licencia"))).willReturn(List.of(
				new ResultadoDeItem(1L, "REASIGNADO", 71L, null, null, null,
						new AvisoAlPaciente(AvisoAlPaciente.SIN_CORREO, "3515550101")),
				new ResultadoDeItem(2L, "SIN_LUGAR", null, "https://akine.app/problems/slot-no-disponible",
						"no atiende", null, null),
				new ResultadoDeItem(3L, "RECHAZADO", null, "https://akine.app/problems/forbidden", "ajeno", null,
						null)));

		mockMvc.perform(post(SEDE + "/turnos/reasignacion-en-lote").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"items\":[{\"turnoId\":1,\"expectedVersion\":0},{\"turnoId\":2,\"expectedVersion\":4},"
								+ "{\"turnoId\":3,\"expectedVersion\":1}],\"profesionalesDestino\":[72,73],"
								+ "\"motivo\":\"Licencia\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reasignados").value(1))
				.andExpect(jsonPath("$.sinLugar").value(1))
				.andExpect(jsonPath("$.rechazados").value(1))
				.andExpect(jsonPath("$.resultados[0].profesionalAnteriorId").value(71))
				.andExpect(jsonPath("$.resultados[0].aviso.estado").value("SIN_CORREO"))
				.andExpect(jsonPath("$.resultados[0].aviso.telefono").value("3515550101"))
				.andExpect(jsonPath("$.resultados[1].aviso").doesNotExist())
				.andExpect(jsonPath("$.resultados[1].problemType").value("https://akine.app/problems/slot-no-disponible"));
	}

	@Test
	@DisplayName("sin profesionales de destino o sin motivo es 400 y no llega al servicio")
	void reasignacion_invalida() throws Exception {
		mockMvc.perform(post(SEDE + "/turnos/reasignacion-en-lote").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"items\":[{\"turnoId\":1,\"expectedVersion\":0}],\"profesionalesDestino\":[],"
								+ "\"motivo\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.profesionalesDestino").value("Los profesionales de destino son obligatorios"))
				.andExpect(jsonPath("$.errors.motivo").value("El motivo es obligatorio"));
		verifyNoInteractions(reasignacion);
	}

	@Test
	@DisplayName("la politica sin tope no publica el campo; con tope lo publica con su version")
	void politica_por_el_json() throws Exception {
		given(politica.ver(any(), eq(7L))).willReturn(new PoliticaDeAgendaView(7L, null, 0));
		mockMvc.perform(get(SEDE + "/agenda/politica").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.maxSobreturnosPorFranja").doesNotExist())
				.andExpect(jsonPath("$.version").value(0));

		given(politica.cambiar(any(), eq(7L), eq(2), eq(0L))).willReturn(new PoliticaDeAgendaView(7L, 2, 1));
		mockMvc.perform(put(SEDE + "/agenda/politica").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"maxSobreturnosPorFranja\":2,\"expectedVersion\":0}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.maxSobreturnosPorFranja").value(2))
				.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	@DisplayName("omitir el tope es 'sin tope'; fuera de rango es 400; version vieja es concurrent-modification")
	void politica_bordes() throws Exception {
		given(politica.cambiar(any(), anyLong(), isNull(), eq(3L))).willReturn(new PoliticaDeAgendaView(7L, null, 4));
		mockMvc.perform(put(SEDE + "/agenda/politica").with(miembro())
						.contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3}"))
				.andExpect(status().isOk());
		verify(politica).cambiar(any(), eq(7L), isNull(), eq(3L));

		mockMvc.perform(put(SEDE + "/agenda/politica").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"maxSobreturnosPorFranja\":21,\"expectedVersion\":3}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.maxSobreturnosPorFranja")
						.value("El tope de sobreturnos no puede superar los 20"));

		given(politica.cambiar(any(), anyLong(), eq(1), eq(0L)))
				.willThrow(new OptimisticLockingFailureException("vieja"));
		mockMvc.perform(put(SEDE + "/agenda/politica").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"maxSobreturnosPorFranja\":1,\"expectedVersion\":0}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/concurrent-modification"));
	}

	@Test
	@DisplayName("el tope alcanzado es 409 sobreturno-tope-alcanzado con el tope")
	void tope_alcanzado() throws Exception {
		given(politica.ver(any(), anyLong())).willThrow(new SobreturnoTopeAlcanzadoException(2));
		mockMvc.perform(get(SEDE + "/agenda/politica").with(miembro()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/sobreturno-tope-alcanzado"))
				.andExpect(jsonPath("$.tope").value(2));
	}
}
