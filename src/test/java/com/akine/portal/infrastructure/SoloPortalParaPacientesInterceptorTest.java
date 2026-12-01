package com.akine.portal.infrastructure;

import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.method.HandlerMethod;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class SoloPortalParaPacientesInterceptorTest {

	@SuppressWarnings("unchecked")
	private SoloPortalParaPacientesInterceptor con(String rol) {
		TenantContextHolder holder = mock(TenantContextHolder.class);
		given(holder.current()).willReturn(Optional.of(
				new RequestTenantContext(1L, 7L, 3L, rol, TenantOperationalStatus.ACTIVA)));
		ObjectProvider<TenantContextHolder> provider = mock(ObjectProvider.class);
		given(provider.getIfAvailable()).willReturn(holder);
		return new SoloPortalParaPacientesInterceptor(provider);
	}

	private static MockHttpServletRequest pedido(String metodo, String ruta) {
		return new MockHttpServletRequest(metodo, ruta);
	}

	private static final HandlerMethod HANDLER = mock(HandlerMethod.class);

	@ParameterizedTest(name = "{0} {1}")
	@DisplayName("un paciente llega a su portal, a /me, al ingreso y a la marca del centro")
	@CsvSource({
			"GET, /api/v1/portal/inicio",
			"POST, /api/v1/portal/turnos",
			"GET, /api/v1/me/contexts",
			"POST, /api/v1/auth/logout",
			"GET, /api/v1/organizations/7/marca",
			"GET, /api/v1/organizations/7/marca/logo/claro"})
	void permitido(String metodo, String ruta) {
		assertThatCode(() -> con("PACIENTE").preHandle(pedido(metodo, ruta), new MockHttpServletResponse(), HANDLER))
				.doesNotThrowAnyException();
	}

	@ParameterizedTest(name = "{0} {1}")
	@DisplayName("un paciente no llega a nada de staff, aunque solo autorice por pertenencia")
	@CsvSource({
			"GET, /api/v1/consultorios/3/ofertas",
			"GET, /api/v1/personas",
			"PUT, /api/v1/organizations/7/marca",
			"GET, /api/v1/organizations/7/portal",
			"GET, /api/v1/personas/5/portal",
			"GET, /api/v1/memberships",
			"GET, /api/v1/mediciones/definiciones",
			"GET, /api/v1/versionado"})
	void bloqueado(String metodo, String ruta) {
		assertThatThrownBy(() -> con("PACIENTE").preHandle(pedido(metodo, ruta), new MockHttpServletResponse(), HANDLER))
				.isInstanceOf(AccessDeniedException.class);
	}

	@ParameterizedTest(name = "{0}")
	@DisplayName("los demas roles no pasan por la lista blanca")
	@CsvSource({"ORG_ADMIN", "PROFESIONAL", "ADMINISTRATIVO"})
	void otros_roles(String rol) {
		assertThatCode(() -> con(rol).preHandle(pedido("GET", "/api/v1/consultorios/3/ofertas"),
				new MockHttpServletResponse(), HANDLER)).doesNotThrowAnyException();
	}
}
