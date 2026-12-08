package com.akine.billing.api;

import com.akine.billing.application.ComprobanteFiscalView;
import com.akine.billing.application.FacturacionDeCobros;
import com.akine.billing.domain.ClaseComprobanteFiscal;
import com.akine.billing.domain.EstadoComprobanteFiscal;
import com.akine.billing.domain.exception.ArcaNoConfiguradaException;
import com.akine.billing.domain.exception.CobroNoAnuladoException;
import com.akine.billing.domain.exception.ComprobanteFiscalNotAccessibleException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.testsupport.SliceDeController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.akine.testsupport.SliceDeController.miembro;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** El borde HTTP de las facturas de los cobros: JSON que sale, problem types y el PDF. */
@WebMvcTest(ComprobanteFiscalController.class)
@Import({SliceDeController.Seguridad.class, BillingApiActor.class})
class ComprobanteFiscalControllerTest {

	private static final String SEDE = "/api/v1/consultorios/7";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private FacturacionDeCobros facturacion;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("facturar devuelve los comprobantes del cobro con letra, numero y CAE")
	void facturar() throws Exception {
		given(facturacion.facturar(any(), eq(7L), eq(55L))).willReturn(List.of(factura()));

		mockMvc.perform(post(SEDE + "/cobros/55/factura").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].clase").value("FACTURA"))
				.andExpect(jsonPath("$[0].estado").value("AUTORIZADO"))
				.andExpect(jsonPath("$[0].letra").value("C"))
				.andExpect(jsonPath("$[0].numero").value("00002-00000001"))
				.andExpect(jsonPath("$[0].cae").value("71234567890123"));
	}

	@Test
	@DisplayName("sin ARCA lista, facturar es 409 arca-no-configurada")
	void facturar_sin_arca() throws Exception {
		given(facturacion.facturar(any(), eq(7L), eq(55L))).willThrow(new ArcaNoConfiguradaException());

		mockMvc.perform(post(SEDE + "/cobros/55/factura").with(miembro()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/arca-no-configurada"));
	}

	@Test
	@DisplayName("la nota de credito de un cobro vigente es 409 cobro-no-anulado")
	void nota_de_credito_de_cobro_vigente() throws Exception {
		given(facturacion.notaDeCredito(any(), eq(7L), eq(55L))).willThrow(new CobroNoAnuladoException(55L));

		mockMvc.perform(post(SEDE + "/cobros/55/factura/nota-de-credito").with(miembro()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/cobro-no-anulado"));
	}

	@Test
	@DisplayName("el listado de la sede pagina y acota el tamano")
	void listado_de_la_sede() throws Exception {
		given(facturacion.deLaSede(any(), eq(7L), eq(PageRequest.of(0, 100))))
				.willReturn(new PageImpl<>(List.of(factura()), PageRequest.of(0, 100), 1));

		mockMvc.perform(get(SEDE + "/comprobantes-fiscales").with(miembro()).param("size", "500"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].numero").value("00002-00000001"))
				.andExpect(jsonPath("$.size").value(100))
				.andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	@DisplayName("el PDF sale inline con su nombre de archivo")
	void pdf() throws Exception {
		given(facturacion.pdf(any(), eq(7L), eq(900L))).willReturn(
				new FacturacionDeCobros.ComprobanteImpreso("factura-c-00002-00000001.pdf", "%PDF-1.7".getBytes()));

		mockMvc.perform(get(SEDE + "/comprobantes-fiscales/900/pdf").with(miembro()))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/pdf"))
				.andExpect(header().string("Content-Disposition",
						org.hamcrest.Matchers.containsString("factura-c-00002-00000001.pdf")));
	}

	@Test
	@DisplayName("el PDF de un comprobante ajeno o sin autorizar es 404")
	void pdf_inaccesible() throws Exception {
		given(facturacion.pdf(any(), eq(7L), eq(900L))).willThrow(new ComprobanteFiscalNotAccessibleException(900L));

		mockMvc.perform(get(SEDE + "/comprobantes-fiscales/900/pdf").with(miembro()))
				.andExpect(status().isNotFound());
	}

	private static ComprobanteFiscalView factura() {
		return new ComprobanteFiscalView(900L, 55L, ClaseComprobanteFiscal.FACTURA, null,
				EstadoComprobanteFiscal.AUTORIZADO, "SIMULADO", "20123456786", 11, "C", "00002-00000001",
				LocalDate.of(2026, 12, 8), new BigDecimal("8500.00"), "ARS", 99, 0L, "Paciente, Sintetico",
				"71234567890123", LocalDate.of(2026, 12, 18), null, 1, Instant.parse("2026-12-08T13:00:00Z"));
	}
}
