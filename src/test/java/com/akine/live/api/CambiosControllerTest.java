package com.akine.live.api;

import com.akine.live.application.CambiosEnVivo;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Quien puede escuchar que: la sede del contexto y solo los temas que su permiso deja ver. */
class CambiosControllerTest {

	private static final long ORG = 1L;
	private static final long SEDE = 3L;

	private final CambiosEnVivo cambios = new CambiosEnVivo();
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final TenantContextHolder tenant = mock(TenantContextHolder.class);
	private CambiosController controller;
	private Set<String> concedidos;

	record Principal(long accountId, Long organizationId, Long consultorioId, boolean platformAdmin)
			implements AuthenticatedPrincipal {
	}

	@BeforeEach
	void armar() {
		var auth = new TestingAuthenticationToken(new Principal(7, ORG, SEDE, false), null, "USER");
		auth.setAuthenticated(true);
		SecurityContextHolder.getContext().setAuthentication(auth);
		when(tenant.current()).thenReturn(Optional.of(
				new RequestTenantContext(7, ORG, SEDE, "ADMINISTRATIVO", TenantOperationalStatus.ACTIVA)));
		concedidos = Set.of();
		when(permisos.evaluate(any(PermissionQuery.class))).thenAnswer(inv -> {
			PermissionQuery q = inv.getArgument(0);
			return concedidos.contains(q.permissionCode()) ? PermissionDecision.concedida("SEDE", false)
					: PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
		});
		controller = new CambiosController(cambios, permisos, tenant);
	}

	@AfterEach
	void limpiar() {
		SecurityContextHolder.clearContext();
		controller.apagar();
	}

	@Test
	void otra_sede_que_la_del_contexto_es_404() {
		concedidos = Set.of(CambiosController.TURNO_READ);
		assertThatThrownBy(() -> controller.cambios(SEDE + 1, new MockHttpServletResponse()))
				.isInstanceOf(ResponseStatusException.class)
				.hasMessageContaining("404");
	}

	@Test
	void sin_permiso_de_turnos_ni_caja_es_403() {
		assertThatThrownBy(() -> controller.cambios(SEDE, new MockHttpServletResponse()))
				.isInstanceOf(AccessDeniedException.class);
		assertThat(cambios.suscriptas()).isZero();
	}

	@Test
	void solo_recibe_los_temas_que_puede_ver_y_sin_buffer_del_proxy() {
		concedidos = Set.of(CambiosController.TURNO_READ);
		MockHttpServletResponse response = new MockHttpServletResponse();

		controller.cambios(SEDE, response);

		assertThat(response.getHeader(CambiosController.SIN_BUFFER_DEL_PROXY)).isEqualTo("no");
		assertThat(cambios.suscriptas()).isEqualTo(1);
		assertThat(controller.abiertos()).isEqualTo(1);
	}

	@Test
	void solo_con_permiso_de_cobros_tambien_escucha() {
		concedidos = Set.of(CambiosController.COBRO_REGISTER);

		controller.cambios(SEDE, new MockHttpServletResponse());

		assertThat(cambios.suscriptas()).isEqualTo(1);
	}
}
