package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.Cotizacion;
import com.akine.organization.application.LineaDeCotizacion;
import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.PrecioService;
import com.akine.organization.application.PrecioService.PreciosVigentes;
import com.akine.organization.application.ActualizadorDeTipoDeCambio;
import com.akine.organization.application.TipoDeCambioService;
import com.akine.organization.application.FuenteDeTipoDeCambio;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato HTTP de los precios en dolares de la plataforma, el tipo de cambio, la cotizacion del
 * centro y el listado publico (spec §4, §10 y §16).
 */
@WebMvcTest({PrecioController.class, PrecioPublicoController.class, TipoDeCambioController.class})
@Import(ApiSliceSecurityConfig.class)
class PrecioControllerTest {

	private static final Instant DESDE = Instant.parse("2026-12-01T03:00:00Z");

	@Autowired private MockMvc mockMvc;
	@MockitoBean private PrecioService precios;
	@MockitoBean private TipoDeCambioService tiposDeCambio;
	@MockitoBean private ActualizadorDeTipoDeCambio actualizador;
	@MockitoBean private PasarelaDePago pasarela;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("Publico: precios, escalones y tipo de cambio vigentes, cacheables un minuto, sin sesion")
	void publico() throws Exception {
		given(precios.vigentes(any())).willReturn(vigentes(new TipoDeCambio(new BigDecimal("1200.00"), DESDE, 1L)));
		given(pasarela.habilitada()).willReturn(true);
		given(precios.completos(any())).willReturn(true);

		mockMvc.perform(get("/api/v1/public/precios"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", containsString("max-age=60")))
				.andExpect(jsonPath("$.precios[0].concepto").value("PLAN"))
				.andExpect(jsonPath("$.precios[0].servicios").value("AMBOS"))
				.andExpect(jsonPath("$.escalones[0].mesesDesde").value(6))
				.andExpect(jsonPath("$.tipoDeCambio.arsPorUsd").value(1200.00))
				.andExpect(jsonPath("$.tipoDeCambio.cargadoPor").doesNotExist())
				.andExpect(jsonPath("$.pagoEnLinea").value(true));
	}

	@Test
	@DisplayName("Publico sin tipo de cambio cargado: 200 igual, sin el campo")
	void publico_sinTipoDeCambio() throws Exception {
		given(precios.vigentes(any())).willReturn(vigentes(null));

		mockMvc.perform(get("/api/v1/public/precios"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tipoDeCambio").doesNotExist())
				.andExpect(jsonPath("$.pagoEnLinea").value(false));
	}

	@Test
	@DisplayName("La plataforma lee lo vigente y el historial")
	void plataforma_lee() throws Exception {
		given(precios.vigentes(any())).willReturn(vigentes(null));
		given(precios.historial()).willReturn(List.of(vigentes(null)));

		mockMvc.perform(get("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.precios[0].codigo").value("BASE"));
		mockMvc.perform(get("/api/v1/platform/precios/historial").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].precios[0].montoMensual").value(20.00));
	}

	@Test
	@DisplayName("Cargar una tanda: 201 con los servicios de cada precio; una tanda invalida es 400")
	void cargar() throws Exception {
		given(precios.cargar(any(), eq(1L))).willReturn(vigentes(null))
				.willThrow(new IllegalArgumentException("Ya hay una tanda de precios con esa vigencia"));
		String cuerpo = """
				{"precios":[{"concepto":"PLAN","codigo":"BASE","servicios":"AMBOS","montoMensual":20.00},
				            {"concepto":"ADICIONAL","codigo":"IA","montoMensual":15.00}],
				 "escalones":[{"mesesDesde":6,"porcentaje":10.00}],"vigenteDesde":"2026-12-01T03:00:00Z"}""";

		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.precios[0].servicios").value("AMBOS"));
		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("Quien no es de plataforma no carga precios ni tipo de cambio: 403")
	void cargar_sin_rol_403() throws Exception {
		willThrow(new AccessDeniedException("no")).given(authorizationGuard).requirePlatformAdmin(false);

		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.miembro(2L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"precios\":[{\"concepto\":\"PLAN\",\"codigo\":\"BASE\",\"montoMensual\":1}]}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/platform/tipo-de-cambio").with(ApiActors.miembro(2L))
						.contentType(MediaType.APPLICATION_JSON).content("{\"arsPorUsd\":1200}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/platform/tipo-de-cambio").with(ApiActors.miembro(2L)))
				.andExpect(status().isForbidden());

		verifyNoInteractions(precios, tiposDeCambio);
	}

	@Test
	@DisplayName("Tipo de cambio: vigente (o nulo), cargar 201, vigencia repetida 400 e historial")
	void tipoDeCambio() throws Exception {
		TipoDeCambio tc = new TipoDeCambio(new BigDecimal("1200.00"), DESDE, 1L);
		given(tiposDeCambio.vigente(any())).willReturn(Optional.of(tc), Optional.empty());
		given(tiposDeCambio.cargar(any(), any(), eq(1L))).willReturn(tc)
				.willThrow(new IllegalArgumentException("Ya hay un tipo de cambio con esa vigencia"));
		given(tiposDeCambio.historial()).willReturn(List.of(tc));
		String ruta = "/api/v1/platform/tipo-de-cambio";

		mockMvc.perform(get(ruta).with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.vigente.arsPorUsd").value(1200.00))
				.andExpect(jsonPath("$.vigente.cargadoPor").value(1));
		mockMvc.perform(get(ruta).with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.vigente").doesNotExist());
		String cuerpo = "{\"arsPorUsd\":1200.00,\"vigenteDesde\":\"2026-12-01T03:00:00Z\"}";
		mockMvc.perform(post(ruta).with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.vigenteDesde").value("2026-12-01T03:00:00Z"));
		mockMvc.perform(post(ruta).with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(ruta).with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get(ruta + "/historial").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].arsPorUsd").value(1200.00));
	}

	@Test
	@DisplayName("Traer de internet: 200 con lo publicado; fuente caida 503 con Retry-After; sin rol 403")
	void traerDeInternet() throws Exception {
		TipoDeCambio tc = new TipoDeCambio(new BigDecimal("1645.00"), DESDE, null, TipoDeCambio.Origen.AUTOMATICO);
		FuenteDeTipoDeCambio.CotizacionPublicada cotizacion = new FuenteDeTipoDeCambio.CotizacionPublicada(
				new BigDecimal("1645"), DESDE, "Banco Nación");
		given(actualizador.actualizar(1L))
				.willReturn(new TipoDeCambioService.ActualizacionDeTipoDeCambio(tc, true, cotizacion))
				.willThrow(new TipoDeCambioNoDisponibleException("caida"));
		String ruta = "/api/v1/platform/tipo-de-cambio/desde-internet";

		mockMvc.perform(post(ruta).with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.actualizado").value(true))
				.andExpect(jsonPath("$.vigente.origen").value("AUTOMATICO"))
				.andExpect(jsonPath("$.publicado").value(1645))
				.andExpect(jsonPath("$.fuente").value("Banco Nación"));
		mockMvc.perform(post(ruta).with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().exists("Retry-After"))
				.andExpect(jsonPath("$.type", endsWith("tipo-de-cambio-no-disponible")));

		willThrow(new AccessDeniedException("no")).given(authorizationGuard).requirePlatformAdmin(false);
		mockMvc.perform(post(ruta).with(ApiActors.miembro(2L))).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("Cotizar devuelve dolares, tipo de cambio y total en pesos; si falta un precio o el tipo de cambio es 409")
	void cotizar() throws Exception {
		Cotizacion cotizacion = new Cotizacion(new BigDecimal("80.00"), new BigDecimal("960.00"),
				new BigDecimal("15.00"), new BigDecimal("144.00"), new BigDecimal("816.00"),
				List.of(new LineaDeCotizacion(ConceptoDePrecio.PLAN, "CRECIMIENTO", CombinacionDeServicios.AMBOS,
								new BigDecimal("65.00")),
						new LineaDeCotizacion(ConceptoDePrecio.ADICIONAL, "IA", null, new BigDecimal("15.00"))),
				new BigDecimal("1200.00"), DESDE, new BigDecimal("979200.00"));
		given(precios.cotizarContratacion(7L, 12)).willReturn(cotizacion)
				.willThrow(new PrecioNoDefinidoException(ConceptoDePrecio.PLAN, "BASE", CombinacionDeServicios.AMBOS))
				.willThrow(PrecioNoDefinidoException.sinTipoDeCambio());
		String ruta = "/api/v1/organizations/7/subscription/cotizacion";

		mockMvc.perform(get(ruta).param("meses", "12").with(ApiActors.miembro(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.meses").value(12))
				.andExpect(jsonPath("$.mensualUsd").value(80.00))
				.andExpect(jsonPath("$.totalUsd").value(816.00))
				.andExpect(jsonPath("$.arsPorUsd").value(1200.00))
				.andExpect(jsonPath("$.totalArs").value(979200.00))
				.andExpect(jsonPath("$.tipoDeCambioDesde").value("2026-12-01T03:00:00Z"))
				.andExpect(jsonPath("$.desglose[0].servicios").value("AMBOS"))
				.andExpect(jsonPath("$.desglose[1].codigo").value("IA"));
		mockMvc.perform(get(ruta).param("meses", "12").with(ApiActors.miembro(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("precio-no-definido")))
				.andExpect(jsonPath("$.falta").value("PRECIO"))
				.andExpect(jsonPath("$.concepto").value("PLAN"))
				.andExpect(jsonPath("$.servicios").value("AMBOS"));
		mockMvc.perform(get(ruta).param("meses", "12").with(ApiActors.miembro(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("precio-no-definido")))
				.andExpect(jsonPath("$.falta").value("TIPO_DE_CAMBIO"))
				.andExpect(jsonPath("$.concepto").doesNotExist());
	}

	private static PreciosVigentes vigentes(TipoDeCambio tipoDeCambio) {
		return new PreciosVigentes(
				List.of(new Precio(ConceptoDePrecio.PLAN, "BASE", CombinacionDeServicios.AMBOS, new BigDecimal("20.00"),
						DESDE)),
				List.of(new DescuentoPorMeses(6, new BigDecimal("10.00"), DESDE)), tipoDeCambio);
	}
}
