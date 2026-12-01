package com.akine.portal.infrastructure;

import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Lista blanca para el rol {@code PACIENTE} (diseno §5.4).
 *
 * <p>Hasta el portal ninguna cuenta podia tener ese rol, y varias lecturas de staff autorizan con
 * la sola pertenencia (ofertas, habilitaciones, precios, sedes). En vez de revisar modulo por
 * modulo, un paciente solo llega a lo que esta lista nombra; todo lo demas es 403. Lista blanca y
 * no negra: un endpoint nuevo queda cerrado por defecto.
 */
@Component
public class SoloPortalParaPacientesInterceptor implements HandlerInterceptor {

	private static final List<String> PREFIJOS_PERMITIDOS = List.of(
			"/api/v1/portal", "/api/v1/me", "/api/v1/auth", "/api/v1/terms", "/api/v1/version",
			"/api/v1/public");

	/** La marca del centro y sus logos: el shell del portal los muestra. Solo lectura. */
	private static final Pattern MARCA = Pattern.compile("^/api/v1/organizations/\\d+/marca(/logo/[A-Za-z_-]+)?$");

	private static final org.springframework.web.util.UrlPathHelper RUTAS = new org.springframework.web.util.UrlPathHelper();

	private final ObjectProvider<TenantContextHolder> tenantContextHolder;

	SoloPortalParaPacientesInterceptor(ObjectProvider<TenantContextHolder> tenantContextHolder) {
		this.tenantContextHolder = tenantContextHolder;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!(handler instanceof HandlerMethod)) {
			return true;
		}
		TenantContextHolder holder = tenantContextHolder.getIfAvailable();
		String rol = holder == null ? null
				: holder.current().map(RequestTenantContext::roleCode).orElse(null);
		if (!"PACIENTE".equals(rol)) {
			return true;
		}
		// Decodificada y sin context path, como platform.RequestPaths (que este modulo no puede importar).
		String ruta = RUTAS.getPathWithinApplication(request);
		// Con borde de segmento: "/api/v1/me" no puede abrir "/api/v1/memberships" ni "/api/v1/mediciones".
		if (PREFIJOS_PERMITIDOS.stream().anyMatch(p -> ruta.equals(p) || ruta.startsWith(p + "/"))) {
			return true;
		}
		if ("GET".equals(request.getMethod()) && MARCA.matcher(ruta).matches()) {
			return true;
		}
		throw new AccessDeniedException("Un paciente solo accede al portal del paciente");
	}
}
