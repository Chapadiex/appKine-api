package com.akine.platform.spi.tenant;

import java.util.Optional;

/**
 * Busqueda de tenants por subdominio y por id, para resolver el {@code Host} y armar enlaces
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p><b>Puerto invertido</b>, como {@link MembershipDirectory}: lo declara {@code platform} y lo
 * implementa {@code organization.infrastructure}. {@code platform} nunca compila contra
 * {@code organization} y el grafo de modulos queda aciclico.
 *
 * <p>Solo devuelve organizaciones vigentes: una dada de baja no tiene subdominio.
 */
public interface DirectorioDeTenants {

	/** El tenant vigente con ese slug (comparacion exacta en minusculas), o vacio. */
	Optional<TenantPublico> porSlug(String slug);

	/** El tenant vigente con ese id, o vacio. */
	Optional<TenantPublico> porId(long organizationId);
}
