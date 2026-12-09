package com.akine.platform.spi.tenant;

/**
 * Lo que se puede decir de un tenant a partir de su subdominio, sin sesion.
 *
 * <p>Nombre y slug son publicos por construccion: el slug es la direccion del centro y el nombre es
 * lo que la pantalla de login del subdominio muestra. Nada mas sale de aca.
 *
 * @param organizationId el tenant
 * @param slug           su subdominio
 * @param nombre         nombre comercial del centro
 */
public record TenantPublico(long organizationId, String slug, String nombre) {
}
