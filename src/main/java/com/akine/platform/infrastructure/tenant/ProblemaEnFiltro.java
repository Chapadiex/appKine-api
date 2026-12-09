package com.akine.platform.infrastructure.tenant;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import com.akine.platform.infrastructure.security.RequestPaths;
import com.akine.platform.spi.problem.ProblemType;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Problem Details (RFC 7807) escrito a mano por los filtros de tenancy, con la misma forma que
 * {@code TenantContextFilter}: un filtro corre fuera del {@code DispatcherServlet} y lo que lance no
 * pasa por ningun advice.
 */
final class ProblemaEnFiltro {

	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private ProblemaEnFiltro() {
		// Utilidad.
	}

	static void escribir(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
			ProblemType tipo, String titulo, String detalle) throws IOException {
		if (response.isCommitted()) {
			return;
		}
		Map<String, Object> cuerpo = new LinkedHashMap<>();
		cuerpo.put("type", tipo.uri().toString());
		cuerpo.put("title", titulo);
		cuerpo.put("status", status.value());
		cuerpo.put("detail", detalle);
		cuerpo.put("instance", RequestPaths.de(request));

		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write(JSON.writeValueAsString(cuerpo));
		response.getWriter().flush();
	}

	/** El 404 de siempre: para quien no tiene acceso, el recurso no existe. */
	static void noEncontrado(HttpServletRequest request, HttpServletResponse response) throws IOException {
		escribir(request, response, HttpStatus.NOT_FOUND, ProblemType.NOT_FOUND,
				"Recurso no encontrado", "El recurso solicitado no existe o no esta disponible.");
	}

	/** Cuenta que no puede operar desde este host (raiz para quien no es la plataforma). */
	static void hostIncorrecto(HttpServletRequest request, HttpServletResponse response) throws IOException {
		escribir(request, response, HttpStatus.FORBIDDEN, ProblemType.WRONG_TENANT_HOST,
				"Entra por el subdominio de tu centro",
				"Esta direccion es la de la plataforma. Para trabajar en tu centro entra por su subdominio.");
	}
}
