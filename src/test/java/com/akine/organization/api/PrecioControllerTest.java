package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.Cotizacion;
import com.akine.organization.application.LineaDeCotizacion;
import com.akine.organization.application.PrecioService;
import com.akine.organization.application.PrecioService.PreciosVigentes;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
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

/** Contrato HTTP de los precios de la plataforma, la cotizacion del centro y el listado publico (spec §4, §10). */
@WebMvcTest({PrecioController.class, PrecioPublicoController.class})
@Import(ApiSliceSecurityConfig.class)
class PrecioControllerTest {

	private static final Instant DESDE = Instant.parse("2026-12-01T03:00:00Z");

	@Autowired private MockMvc mockMvc;
	@MockitoBean private PrecioService precios;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;

	@Test
	@DisplayName("Publico: precios vigentes cacheables un minuto, sin sesion")
	void publico() throws Exception {
		given(precios.vigentes(any())).willReturn(vigentes());

		mockMvc.perform(get("/api/v1/public/precios"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", containsString("max-age=60")))
				.andExpect(jsonPath("$.precios[0].concepto").value("PLAN"))
				.andExpect(jsonPath("$.escalones[0].mesesDesde").value(6));
	}

	@Test
	@DisplayName("La plataforma lee lo vigente y el historial")
	void plataforma_lee() throws Exception {
		given(precios.vigentes(any())).willReturn(vigentes());
		given(precios.historial()).willReturn(List.of(vigentes()));

		mockMvc.perform(get("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.precios[0].codigo").value("BASE"));
		mockMvc.perform(get("/api/v1/platform/precios/historial").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].precios[0].montoMensual").value(30000.00));
	}

	@Test
	@DisplayName("Cargar una tanda: 201; una tanda invalida es 400")
	void cargar() throws Exception {
		given(precios.cargar(any(), eq(1L))).willReturn(vigentes())
				.willThrow(new IllegalArgumentException("Ya hay una tanda de precios con esa vigencia"));
		String cuerpo = """
				{"precios":[{"concepto":"PLAN","codigo":"BASE","montoMensual":30000.00}],
				 "escalones":[{"mesesDesde":6,"porcentaje":10.00}],"vigenteDesde":"2026-12-01T03:00:00Z"}""";

		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.precios[0].concepto").value("PLAN"));
		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("Quien no es de plataforma no carga precios: 403")
	void cargar_sin_rol_403() throws Exception {
		willThrow(new AccessDeniedException("no")).given(authorizationGuard).requirePlatformAdmin(false);

		mockMvc.perform(post("/api/v1/platform/precios").with(ApiActors.miembro(2L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"precios\":[{\"concepto\":\"PLAN\",\"codigo\":\"BASE\",\"montoMensual\":1}]}"))
				.andExpect(status().isForbidden());

		verifyNoInteractions(precios);
	}

	@Test
	@DisplayName("Cotizar devuelve el desglose; si falta un precio es 409 precio-no-definido")
	void cotizar() throws Exception {
		Cotizacion cotizacion = new Cotizacion(new BigDecimal("30000.00"), new BigDecimal("180000.00"),
				new BigDecimal("10.00"), new BigDecimal("18000.00"), new BigDecimal("162000.00"),
				List.of(new LineaDeCotizacion(ConceptoDePrecio.PLAN, "BASE", new BigDecimal("30000.00"))));
		given(precios.cotizarContratacion(7L, 6)).willReturn(cotizacion)
				.willThrow(new PrecioNoDefinidoException(ConceptoDePrecio.SEGUNDO_SERVICIO, null));
		String ruta = "/api/v1/organizations/7/subscription/cotizacion";

		mockMvc.perform(get(ruta).param("meses", "6").with(ApiActors.miembro(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.meses").value(6))
				.andExpect(jsonPath("$.total").value(162000.00))
				.andExpect(jsonPath("$.desglose[0].codigo").value("BASE"));
		mockMvc.perform(get(ruta).param("meses", "6").with(ApiActors.miembro(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(endsWith("precio-no-definido")))
				.andExpect(jsonPath("$.concepto").value("SEGUNDO_SERVICIO"))
				.andExpect(jsonPath("$.codigo").doesNotExist());
	}

	private static PreciosVigentes vigentes() {
		return new PreciosVigentes(
				List.of(new Precio(ConceptoDePrecio.PLAN, "BASE", new BigDecimal("30000.00"), DESDE)),
				List.of(new DescuentoPorMeses(6, new BigDecimal("10.00"), DESDE)));
	}
}
