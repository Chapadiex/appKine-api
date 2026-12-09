package com.akine.billing.api;

import com.akine.billing.application.FinanciadorPagoView;
import com.akine.billing.application.LiquidacionService;
import com.akine.billing.application.LiquidacionService.AjusteView;
import com.akine.billing.application.LiquidacionService.EstadoDeCuenta;
import com.akine.billing.application.LiquidacionService.Ingreso;
import com.akine.billing.application.LiquidacionService.IngresoView;
import com.akine.billing.application.LiquidacionService.LiquidacionConSaldo;
import com.akine.billing.application.LiquidacionService.TramoDeAntiguedad;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.PresentacionAjuste;
import com.akine.billing.domain.exception.SaldoNoSeDaDeBajaException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.testsupport.SliceDeController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.akine.testsupport.SliceDeController.miembro;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El borde HTTP de lo que pasa despues de presentar (V59): que publica el JSON del ingreso, del estado de
 * cuenta, de la retencion y de la baja de saldo, y que rechaza la validacion sin llegar al servicio.
 */
@WebMvcTest(LiquidacionController.class)
@Import({SliceDeController.Seguridad.class, BillingApiActor.class})
class LiquidacionControllerTest {

	private static final String SEDE = "/api/v1/consultorios/7";
	private static final UUID INGRESO = UUID.fromString("1d5b9a6e-0f2c-4b6f-9a1e-77c0b6b2f001");

	@Autowired private MockMvc mockMvc;
	@MockitoBean private LiquidacionService liquidaciones;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("el ingreso llega repartido al servicio y responde 201 con sus partes y el ingresoId")
	void ingreso_por_el_json() throws Exception {
		given(liquidaciones.ingresar(any(), eq(7L), eq(31L), any())).willReturn(new IngresoView(
				INGRESO, new BigDecimal("9700.00"), List.of(pago(1L, 88L, "5700.00"), pago(2L, 89L, "4000.00"))));

		mockMvc.perform(post(SEDE + "/financiadores/31/ingresos").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"importe\":9700.00,\"medio\":\"TRANSFERENCIA\",\"fechaPago\":\"2026-12-04\","
								+ "\"referencia\":\"TRF-1\",\"idempotencyKey\":\"k-1\",\"imputaciones\":["
								+ "{\"presentacionId\":88,\"importe\":5700.00},{\"presentacionId\":89,\"importe\":4000.00}]}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingresoId").value(INGRESO.toString()))
				.andExpect(jsonPath("$.pagos.length()").value(2))
				.andExpect(jsonPath("$.pagos[0].ingresoId").value(INGRESO.toString()))
				.andExpect(jsonPath("$.pagos[1].presentacionId").value(89));

		ArgumentCaptor<Ingreso> ingreso = ArgumentCaptor.forClass(Ingreso.class);
		verify(liquidaciones).ingresar(any(), eq(7L), eq(31L), ingreso.capture());
		assertThat(ingreso.getValue().imputaciones()).hasSize(2);
		assertThat(ingreso.getValue().imputaciones().getFirst().importe()).isEqualByComparingTo("5700.00");
		assertThat(ingreso.getValue().medio()).isEqualTo(MedioDePago.TRANSFERENCIA);
	}

	@Test
	@DisplayName("sin imputaciones es 400; lo imputado que no suma lo ingresado es 400 del servicio")
	void ingreso_invalido() throws Exception {
		mockMvc.perform(post(SEDE + "/financiadores/31/ingresos").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"importe\":100.00,\"medio\":\"TRANSFERENCIA\",\"fechaPago\":\"2026-12-04\","
								+ "\"imputaciones\":[]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.imputaciones").value("Las imputaciones son obligatorias"));
		verifyNoInteractions(liquidaciones);

		given(liquidaciones.ingresar(any(), anyLong(), anyLong(), any()))
				.willThrow(new IllegalArgumentException("Lo imputado (90.00) no suma lo ingresado (100.00)"));
		mockMvc.perform(post(SEDE + "/financiadores/31/ingresos").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"importe\":100.00,\"medio\":\"TRANSFERENCIA\",\"fechaPago\":\"2026-12-04\","
								+ "\"imputaciones\":[{\"presentacionId\":88,\"importe\":90.00}]}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("el estado de cuenta publica totales, los cuatro tramos, las liquidaciones con saldo y los pagos")
	void estado_de_cuenta_por_el_json() throws Exception {
		given(liquidaciones.estadoDeCuenta(any(), eq(7L), eq(31L))).willReturn(new EstadoDeCuenta(
				31L, "OSDE", new BigDecimal("10000.00"), new BigDecimal("1000.00"), new BigDecimal("300.00"),
				new BigDecimal("5700.00"), new BigDecimal("3000.00"), new BigDecimal("4200.00"), 3,
				List.of(new TramoDeAntiguedad("HASTA_30", new BigDecimal("0.00"), 0),
						new TramoDeAntiguedad("DE_31_A_60", new BigDecimal("3000.00"), 1),
						new TramoDeAntiguedad("DE_61_A_90", new BigDecimal("0.00"), 0),
						new TramoDeAntiguedad("MAS_DE_90", new BigDecimal("0.00"), 0)),
				List.of(new LiquidacionConSaldo(88L, 7L, 14, LocalDate.parse("2026-10-01"),
						LocalDate.parse("2026-10-31"), "PRESENTADA", new BigDecimal("10000.00"),
						new BigDecimal("1000.00"), new BigDecimal("300.00"), new BigDecimal("5700.00"),
						new BigDecimal("3000.00"), Instant.parse("2026-10-20T12:00:00Z"), 39)),
				List.of(pago(1L, 88L, "5700.00"))));

		mockMvc.perform(get(SEDE + "/financiadores/31/estado-de-cuenta").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.financiadorNombre").value("OSDE"))
				.andExpect(jsonPath("$.totalRetenido").value(300.00))
				.andExpect(jsonPath("$.sinPresentar").value(4200.00))
				.andExpect(jsonPath("$.prestacionesSinPresentar").value(3))
				.andExpect(jsonPath("$.antiguedad.length()").value(4))
				.andExpect(jsonPath("$.antiguedad[1].tramo").value("DE_31_A_60"))
				.andExpect(jsonPath("$.liquidaciones[0].diasDesdePresentada").value(39))
				.andExpect(jsonPath("$.liquidaciones[0].numero").value(14))
				.andExpect(jsonPath("$.pagos[0].importe").value(5700.00));
	}

	@Test
	@DisplayName("el resumen de obras sociales publica una fila por financiador con su saldo")
	void resumen_de_financiadores_por_el_json() throws Exception {
		given(liquidaciones.resumenDeFinanciadores(any(), eq(7L))).willReturn(List.of(
				new LiquidacionService.ResumenDeFinanciador(31L, "OSDE", new BigDecimal("10000.00"),
						new BigDecimal("1000.00"), new BigDecimal("300.00"), new BigDecimal("5700.00"),
						new BigDecimal("3000.00"), new BigDecimal("4200.00"), 3)));

		mockMvc.perform(get(SEDE + "/financiadores/estados-de-cuenta").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].financiadorId").value(31))
				.andExpect(jsonPath("$[0].financiadorNombre").value("OSDE"))
				.andExpect(jsonPath("$[0].saldo").value(3000.00))
				.andExpect(jsonPath("$[0].prestacionesSinPresentar").value(3));
	}

	@Test
	@DisplayName("la retencion responde 201; sin tipo o sin motivo es 400; el listado las devuelve")
	void ajustes_por_el_json() throws Exception {
		AjusteView retencion = new AjusteView(12L, 88L, "RETENCION", new BigDecimal("300.00"),
				"Ingresos brutos", Instant.parse("2026-12-04T14:00:00Z"));
		given(liquidaciones.registrarAjuste(any(), eq(7L), eq(88L), eq(PresentacionAjuste.Tipo.RETENCION),
				any(), eq("Ingresos brutos"))).willReturn(retencion);
		given(liquidaciones.ajustesDe(any(), eq(7L), eq(88L))).willReturn(List.of(retencion));

		mockMvc.perform(post(SEDE + "/presentaciones/88/ajustes").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"tipo\":\"RETENCION\",\"importe\":300.00,\"motivo\":\"Ingresos brutos\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.tipo").value("RETENCION"))
				.andExpect(jsonPath("$.importe").value(300.00));

		mockMvc.perform(post(SEDE + "/presentaciones/88/ajustes").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"importe\":300.00,\"motivo\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.tipo").value("El tipo de ajuste es obligatorio"))
				.andExpect(jsonPath("$.errors.motivo").value("El motivo es obligatorio"));

		mockMvc.perform(get(SEDE + "/presentaciones/88/ajustes").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].motivo").value("Ingresos brutos"));
	}

	@Test
	@DisplayName("la baja de saldo devuelve lo resignado; una deuda que no la admite es 409 conflict")
	void baja_de_saldo_por_el_json() throws Exception {
		given(liquidaciones.darDeBajaElSaldo(any(), eq(7L), eq(4100L), eq("No admite reclamo"), eq(3L)))
				.willReturn(new BigDecimal("1000.00"));
		mockMvc.perform(post(SEDE + "/obligaciones/4100/baja-de-saldo").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"motivo\":\"No admite reclamo\",\"expectedVersion\":3}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.obligacionId").value(4100))
				.andExpect(jsonPath("$.importe").value(1000.00));

		given(liquidaciones.darDeBajaElSaldo(any(), anyLong(), eq(4101L), any(), anyLong()))
				.willThrow(new SaldoNoSeDaDeBajaException(4101L, "PENDIENTE",
						"solo se da de baja el resto de una deuda cobrada en parte"));
		mockMvc.perform(post(SEDE + "/obligaciones/4101/baja-de-saldo").with(miembro())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"motivo\":\"x\",\"expectedVersion\":0}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/conflict"))
				.andExpect(jsonPath("$.estado").value("PENDIENTE"));

		mockMvc.perform(post(SEDE + "/obligaciones/4100/baja-de-saldo").with(miembro())
						.contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.motivo").value("El motivo es obligatorio"));
	}

	private static FinanciadorPagoView pago(long id, long presentacionId, String importe) {
		return new FinanciadorPagoView(id, presentacionId, 31L, new BigDecimal(importe), "ARS",
				MedioDePago.TRANSFERENCIA, LocalDate.parse("2026-12-04"), "TRF-1", null,
				Instant.parse("2026-12-04T14:00:00Z"), INGRESO);
	}
}
