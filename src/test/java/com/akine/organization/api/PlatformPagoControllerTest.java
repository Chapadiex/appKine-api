package com.akine.organization.api;

import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IntentoDePagoDePlataformaView;
import com.akine.organization.application.PagoService;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.OrigenDeIntento;
import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.spi.ReintentoDeAltaPorCompra;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.exception.CobroNoAdmitidoException;
import com.akine.organization.domain.exception.IntentoNoARevisarException;
import com.akine.organization.domain.exception.PagoDevueltoEnMercadoPagoException;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de la bandeja de pagos de la plataforma (27/11/2026). */
@WebMvcTest(PlatformPagoController.class)
@Import(ApiSliceSecurityConfig.class)
class PlatformPagoControllerTest {

	private static final UUID REFERENCIA = UUID.fromString("7f0c1c1e-2f6e-4a63-9c52-0d5f3a1b9a10");
	private static final String RUTA = "/api/v1/platform/pagos";

	@Autowired private MockMvc mockMvc;
	@MockitoBean private PagoService service;
	@MockitoBean private AuthorizationGuard authorizationGuard;
	@MockitoBean private TenantContextHolder tenantContextHolder;
	@MockitoBean private ReintentoDeAltaPorCompra reintento;
	@MockitoBean private AltaPorCompra altaPorCompra;

	@Test
	@DisplayName("Reintentar el alta de una compra la corre y devuelve la vista con la compra LISTA")
	void reintentar_alta() throws Exception {
		given(service.verParaPlataforma(REFERENCIA)).willReturn(new IntentoDePagoDePlataformaView(REFERENCIA, 9L,
				"Centro Comprado", EstadoDeIntento.APROBADO, OrigenDeIntento.COMPRA, EstadoDeCompra.LISTA, null, false,
				"BASE", 1, new BigDecimal("20.00"), new BigDecimal("2000.00"), new BigDecimal("40000.00"), "ARS",
				null, "123", "approved", 55L, Instant.parse("2026-11-28T12:00:00Z"), null));

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/reintentar-alta").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.origen").value("COMPRA"))
				.andExpect(jsonPath("$.estadoCompra").value("LISTA"))
				.andExpect(jsonPath("$.organizationId").value(9));
		verify(altaPorCompra).exigirReintentable(REFERENCIA);
		verify(reintento).reintentar(REFERENCIA);
	}

	@Test
	@DisplayName("Reintentar algo que no lo admite es 409 conflict y no corre el alta")
	void reintentar_no_admitido_es_409() throws Exception {
		willThrow(new CompraNoReintentableException("La compra ya se cerro sin cobro"))
				.given(altaPorCompra).exigirReintentable(REFERENCIA);

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/reintentar-alta").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith("conflict")))
				.andExpect(jsonPath("$.detail").value("La compra ya se cerro sin cobro"));
		verifyNoInteractions(reintento);
	}

	@Test
	@DisplayName("La plataforma lista los pagos con el total a revisar")
	void lista() throws Exception {
		given(service.listarParaPlataforma(any(), any(), any()))
				.willReturn(new PageImpl<>(List.of(vista(EstadoDeIntento.A_REVISAR))));
		given(service.cantidadARevisar()).willReturn(3L);

		mockMvc.perform(get(RUTA).param("estado", "A_REVISAR").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].referencia").value(REFERENCIA.toString()))
				.andExpect(jsonPath("$.content[0].nombreCentro").value("Centro Norte"))
				.andExpect(jsonPath("$.content[0].estado").value("A_REVISAR"))
				.andExpect(jsonPath("$.aRevisar").value(3));
	}

	@Test
	@DisplayName("Registrar el cobro de una suscripcion suspendida es 409 subscription-suspended")
	void registrar_cobro_suspendida_es_409() throws Exception {
		given(service.registrarCobroDeIntento(REFERENCIA, 1L))
				.willThrow(new CobroNoAdmitidoException(7L, SubscriptionStatus.SUSPENDIDA));

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/registrar-cobro").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith("subscription-suspended")))
				.andExpect(jsonPath("$.subscriptionStatus").value("SUSPENDIDA"));
	}

	@Test
	@DisplayName("Registrar el cobro lo devuelve APROBADO, y un intento ya resuelto es 409 conflict")
	void registrar_cobro_y_ya_resuelto() throws Exception {
		given(service.registrarCobroDeIntento(REFERENCIA, 1L)).willReturn(vista(EstadoDeIntento.APROBADO))
				.willThrow(new IntentoNoARevisarException(EstadoDeIntento.APROBADO));

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/registrar-cobro").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("APROBADO"));
		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/registrar-cobro").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith("conflict")));
	}

	@Test
	@DisplayName("Registrar el cobro de un pago devuelto en Mercado Pago es 409 con el detalle")
	void registrar_cobro_de_pago_devuelto_es_409() throws Exception {
		given(service.registrarCobroDeIntento(REFERENCIA, 1L))
				.willThrow(new PagoDevueltoEnMercadoPagoException("123", "refunded"));

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/registrar-cobro").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Pago devuelto en Mercado Pago"))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("refunded")));
	}

	@Test
	@DisplayName("Resolver sin nota o con una nota de mas de 200 caracteres es 400 y no llega al servicio")
	void resolver_pide_nota() throws Exception {
		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/resolver").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content("{\"nota\":\"  \"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/resolver").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"nota\":\"" + "x".repeat(201) + "\"}"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(service);
	}

	@Test
	@DisplayName("Resolver con nota devuelve el pago RECHAZADO")
	void resolver_con_nota() throws Exception {
		given(service.resolverSinCobro(REFERENCIA, "Devuelto por fuera", 1L))
				.willReturn(vista(EstadoDeIntento.RECHAZADO));

		mockMvc.perform(post(RUTA + "/" + REFERENCIA + "/resolver").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content("{\"nota\":\"Devuelto por fuera\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("RECHAZADO"));
		verify(service).resolverSinCobro(REFERENCIA, "Devuelto por fuera", 1L);
	}

	@Test
	@DisplayName("Quien no es de plataforma recibe 403")
	void sin_rol_de_plataforma_es_403() throws Exception {
		willThrow(new AccessDeniedException("no")).given(authorizationGuard).requirePlatformAdmin(false);

		mockMvc.perform(get(RUTA).with(ApiActors.miembro(2L))).andExpect(status().isForbidden());

		verifyNoInteractions(service);
	}

	private static IntentoDePagoDePlataformaView vista(EstadoDeIntento estado) {
		return new IntentoDePagoDePlataformaView(REFERENCIA, 7L, "Centro Norte", estado, OrigenDeIntento.CENTRO,
				null, null, false, "BASE", 2,
				new BigDecimal("30.00"), new BigDecimal("2000.00"), new BigDecimal("60000.00"), "ARS", "motivo", "123",
				"approved", null,
				Instant.parse("2026-11-27T12:00:00Z"), null);
	}
}
