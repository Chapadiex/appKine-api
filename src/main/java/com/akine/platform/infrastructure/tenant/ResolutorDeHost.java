package com.akine.platform.infrastructure.tenant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.akine.platform.spi.tenant.DirectorioDeTenants;
import com.akine.platform.spi.tenant.InvalidacionDeTenants;
import com.akine.platform.spi.tenant.TenantPublico;

/**
 * {@code slug -> tenant} con cache en memoria (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p>La busqueda corre en cada request de un subdominio, asi que se cachea con un TTL corto
 * (60 s por defecto). Tambien las respuestas negativas: sin eso, un barrido de subdominios al azar
 * es un barrido de la base. El alta de un tenant invalida su entrada
 * ({@link InvalidacionDeTenants}) para que entrar enseguida a un centro recien aprobado no dependa
 * del TTL.
 *
 * <p><b>Esto no es autorizacion.</b> Que el subdominio exista solo dice de que tenant es el host; la
 * membership se sigue revalidando contra la base en cada request ({@code TenantContextFilter},
 * T-7), sin cache.
 *
 * <p>El cache es del proceso: con mas de una instancia, una invalidacion llega a la que hizo el alta
 * y las demas esperan el TTL. El despliegue de hoy es de una instancia.
 */
final class ResolutorDeHost implements InvalidacionDeTenants {

	/** Tope de entradas: un barrido de slugs al azar no puede crecer el mapa sin limite. */
	static final int MAXIMO_DE_ENTRADAS = 10_000;

	private record Entrada(Optional<TenantPublico> tenant, Instant vence) {
	}

	private final DirectorioDeTenants directorio;
	private final Duration ttl;
	private final Clock clock;
	private final Map<String, Entrada> cache = new ConcurrentHashMap<>();

	ResolutorDeHost(DirectorioDeTenants directorio, Duration ttl, Clock clock) {
		this.directorio = directorio;
		this.ttl = ttl;
		this.clock = clock;
	}

	/** El tenant vigente del slug, o vacio. Una falla de la base se propaga: no se cachea. */
	Optional<TenantPublico> resolver(String slug) {
		String clave = slug.toLowerCase(Locale.ROOT);
		Instant ahora = clock.instant();
		Entrada entrada = cache.get(clave);
		if (entrada != null && ahora.isBefore(entrada.vence())) {
			return entrada.tenant();
		}
		Optional<TenantPublico> tenant = directorio.porSlug(clave);
		if (cache.size() >= MAXIMO_DE_ENTRADAS) {
			cache.values().removeIf(vieja -> !ahora.isBefore(vieja.vence()));
			if (cache.size() >= MAXIMO_DE_ENTRADAS) {
				cache.clear();
			}
		}
		cache.put(clave, new Entrada(tenant, ahora.plus(ttl)));
		return tenant;
	}

	@Override
	public void invalidar(String slug) {
		if (slug != null) {
			cache.remove(slug.toLowerCase(Locale.ROOT));
		}
	}
}
