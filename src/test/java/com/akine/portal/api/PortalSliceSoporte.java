package com.akine.portal.api;

import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Optional;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

/** Seguridad abierta y actor de prueba para los slices {@code @WebMvcTest} del portal. */
@TestConfiguration
@EnableWebSecurity
public class PortalSliceSoporte {

	public static final long ORG = 7L;
	public static final long SEDE = 3L;
	public static final long CUENTA = 42L;

	@Bean
	SecurityFilterChain portalSliceSecurityFilterChain(HttpSecurity http) throws Exception {
		http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
		return http.build();
	}

	public static void contexto(TenantContextHolder holder, String rol) {
		given(holder.current()).willReturn(Optional.of(
				new RequestTenantContext(CUENTA, ORG, SEDE, rol, TenantOperationalStatus.ACTIVA)));
	}

	/** Actor de prueba; lleva el token CSRF porque la cadena del slice no apaga CSRF. */
	public static RequestPostProcessor autenticado() {
		RequestPostProcessor actor = authentication(new UsernamePasswordAuthenticationToken(
				new Principal(CUENTA), "n/a", List.of()));
		return request -> csrf().postProcessRequest(actor.postProcessRequest(request));
	}

	private record Principal(long accountId) implements AuthenticatedPrincipal {
		@Override public boolean platformAdmin() { return false; }
		@Override public Long organizationId() { return ORG; }
		@Override public Long consultorioId() { return SEDE; }
	}
}
