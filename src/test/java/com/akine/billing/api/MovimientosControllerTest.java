package com.akine.billing.api;

import com.akine.billing.application.ContraparteDeMovimiento;
import com.akine.billing.application.MovimientoCajaView;
import com.akine.billing.application.MovimientosDelPeriodo;
import com.akine.billing.application.MovimientosDelPeriodo.MovimientoDelPeriodo;
import com.akine.billing.application.MovimientosDelPeriodo.Resumen;
import com.akine.billing.application.MovimientosDelPeriodo.TotalPorMedio;
import com.akine.billing.domain.OrigenMovimiento;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.testsupport.SliceDeController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static com.akine.testsupport.SliceDeController.miembro;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** El borde HTTP de la pantalla Movimientos: parametros que llegan al servicio y JSON que sale. */
@WebMvcTest(MovimientosController.class)
@Import({SliceDeController.Seguridad.class, BillingApiActor.class})
class MovimientosControllerTest {

	private static final String SEDE = "/api/v1/consultorios/7";
	private static final LocalDate DIA = LocalDate.of(2026, 12, 7);

	@Autowired private MockMvc mockMvc;
	@MockitoBean private MovimientosDelPeriodo movimientos;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("lista con periodo y origenes repetidos, y publica la contraparte")
	void lista_con_contraparte() throws Exception {
		MovimientoCajaView vista = new MovimientoCajaView(
				9001L, 3001L, DIA, "INGRESO", "TRANSFERENCIA", new BigDecimal("120000.00"), "ARS", false,
				"Pago de financiador - presentacion 4", null, "PAGO_FINANCIADOR", 55L, null,
				Instant.parse("2026-12-07T13:00:00Z"), 44L);
		given(movimientos.listar(any(), eq(7L), eq(DIA), eq(DIA), isNull(),
				eq(Set.of(OrigenMovimiento.PAGO_FINANCIADOR, OrigenMovimiento.COBRO)), eq(50), eq(0)))
				.willReturn(List.of(new MovimientoDelPeriodo(vista,
						new ContraparteDeMovimiento(ContraparteDeMovimiento.FINANCIADOR, 31L, "OSDE"))));

		mockMvc.perform(get(SEDE + "/movimientos").with(miembro())
						.param("desde", "2026-12-07").param("hasta", "2026-12-07")
						.param("origen", "PAGO_FINANCIADOR").param("origen", "COBRO"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].movimiento.tipoOrigen").value("PAGO_FINANCIADOR"))
				.andExpect(jsonPath("$[0].contraparte.tipo").value("FINANCIADOR"))
				.andExpect(jsonPath("$[0].contraparte.id").value(31))
				.andExpect(jsonPath("$[0].contraparte.nombre").value("OSDE"));
	}

	@Test
	@DisplayName("el resumen publica totales y medios")
	void resumen() throws Exception {
		given(movimientos.resumen(any(), eq(7L), eq(DIA), eq(DIA))).willReturn(new Resumen(
				DIA, DIA, new BigDecimal("1000.00"), new BigDecimal("300.00"), new BigDecimal("700.00"),
				List.of(new TotalPorMedio("EFECTIVO", new BigDecimal("1000.00"), new BigDecimal("300.00"),
						new BigDecimal("700.00")))));

		mockMvc.perform(get(SEDE + "/movimientos/resumen").with(miembro())
						.param("desde", "2026-12-07").param("hasta", "2026-12-07"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.neto").value(700.00))
				.andExpect(jsonPath("$.porMedio[0].medio").value("EFECTIVO"));
	}

	@Test
	@DisplayName("el resumen sin hasta es 400 y no llega al servicio")
	void resumen_sin_hasta() throws Exception {
		mockMvc.perform(get(SEDE + "/movimientos/resumen").with(miembro()).param("desde", "2026-12-07"))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(movimientos);
	}
}
