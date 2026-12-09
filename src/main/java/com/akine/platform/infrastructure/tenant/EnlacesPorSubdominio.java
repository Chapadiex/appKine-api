package com.akine.platform.infrastructure.tenant;

import java.net.URI;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.akine.platform.spi.tenant.DirectorioDeTenants;
import com.akine.platform.spi.tenant.EnlacesPublicos;
import com.akine.platform.spi.tenant.TenantPublico;

/**
 * Enlaces absolutos al subdominio del centro (docs/diseno/multitenant-subdominios.md §3.7).
 *
 * <p>No inventa una base: toma la del entorno ({@code AKINE_PUBLIC_BASE_URL} y compania) y le
 * inserta {@code {slug}.} delante del host. Asi conserva esquema, puerto y ruta, y el mismo codigo
 * sirve en produccion ({@code https://akine.app} -> {@code https://acme.akine.app}) y en desarrollo
 * ({@code http://localhost:4200} -> {@code http://acme.localhost:4200}). Si el host de la base no es
 * el dominio base, la configuracion esta mal armada: se devuelve la base sin tocar y se avisa una vez.
 */
final class EnlacesPorSubdominio implements EnlacesPublicos {

	private static final Logger log = LoggerFactory.getLogger(EnlacesPorSubdominio.class);

	private final boolean habilitado;
	private final String dominioBase;
	private final DirectorioDeTenants directorio;
	private final AtomicBoolean avisado = new AtomicBoolean();

	EnlacesPorSubdominio(boolean habilitado, String dominioBase, DirectorioDeTenants directorio) {
		this.habilitado = habilitado;
		this.dominioBase = dominioBase;
		this.directorio = directorio;
	}

	@Override
	public String base(String baseConfigurada, Long organizationId) {
		if (!habilitado || organizationId == null || baseConfigurada == null || baseConfigurada.isBlank()) {
			return baseConfigurada;
		}
		Optional<TenantPublico> tenant = directorio.porId(organizationId);
		if (tenant.isEmpty()) {
			return baseConfigurada;
		}
		return conSubdominio(baseConfigurada.strip(), tenant.get().slug());
	}

	String conSubdominio(String base, String slug) {
		URI uri;
		try {
			uri = URI.create(base);
		} catch (IllegalArgumentException malFormada) {
			avisar(base);
			return base;
		}
		String host = uri.getHost();
		// La base puede ser el dominio base o un host debajo de el (el host historico, p. ej.
		// akine.codyssey.site): en los dos casos el enlace del centro es {slug}.{dominioBase}.
		if (uri.getScheme() == null || host == null
				|| !(host.equalsIgnoreCase(dominioBase) || host.toLowerCase(java.util.Locale.ROOT).endsWith("." + dominioBase))) {
			avisar(base);
			return base;
		}
		StringBuilder armada = new StringBuilder(uri.getScheme()).append("://").append(slug).append('.')
				.append(dominioBase);
		if (uri.getPort() >= 0) {
			armada.append(':').append(uri.getPort());
		}
		if (uri.getRawPath() != null) {
			armada.append(uri.getRawPath());
		}
		return armada.toString();
	}

	private void avisar(String base) {
		if (avisado.compareAndSet(false, true)) {
			log.warn("La raiz publica '{}' no esta en el dominio base '{}' (AKINE_BASE_DOMAIN): los "
					+ "enlaces de los centros salen sin subdominio", base, dominioBase);
		}
	}
}
