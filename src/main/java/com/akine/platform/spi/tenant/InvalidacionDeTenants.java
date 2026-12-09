package com.akine.platform.spi.tenant;

/**
 * Descarta lo que {@code platform} tiene cacheado sobre el tenant de un subdominio
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p>La llama {@code organization} cuando un tenant nace, cambia de nombre o se da de baja. El
 * cache tiene un TTL corto que acota cualquier olvido; esto es para que el caso comun —aprobar un
 * centro y entrar a su subdominio enseguida— no espere al TTL.
 */
public interface InvalidacionDeTenants {

	/** Olvida la resolucion del slug, positiva o negativa. Tolera slugs inexistentes. */
	void invalidar(String slug);
}
