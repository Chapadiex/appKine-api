package com.akine.platform.infrastructure.tenant;

/**
 * Los origenes que CORS y la validacion de {@code Origin} del refresh aceptan ademas de la lista
 * exacta: la raiz y {@code https://{slug}.BASE_DOMAIN} con un slug de formato valido y no reservado
 * (docs/diseno/multitenant-subdominios.md §3.6). Nunca un comodin.
 *
 * <p>Con los subdominios apagados no acepta nada: queda solo la lista de {@code AKINE_CORS_ORIGINS}.
 */
public final class OrigenesDeTenant {

	private static final OrigenesDeTenant NINGUNO = new OrigenesDeTenant(null);

	private final ClasificadorDeHost clasificador;

	OrigenesDeTenant(ClasificadorDeHost clasificador) {
		this.clasificador = clasificador;
	}

	/** Sin subdominios: ningun origen extra. */
	public static OrigenesDeTenant ninguno() {
		return NINGUNO;
	}

	/** @param origenCanonico esquema, host y puerto, como los emite un navegador */
	public boolean permite(String origenCanonico) {
		return clasificador != null && clasificador.esOrigenPermitido(origenCanonico);
	}
}
