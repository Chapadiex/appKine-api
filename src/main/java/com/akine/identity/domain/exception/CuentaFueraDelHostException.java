package com.akine.identity.domain.exception;

import java.util.List;

/**
 * La cuenta se autentico bien pero no puede trabajar desde este host
 * (docs/diseno/multitenant-subdominios.md §3.5): en el dominio raiz solo entra la plataforma, y en
 * el subdominio de un centro, solo sus miembros. 403 {@code wrong-tenant-host}.
 *
 * <p>Se lanza recien despues de verificar la contrasena, asi que {@link #centros()} es informacion
 * de la propia cuenta: los subdominios donde si puede entrar, para que el frontend la lleve.
 */
public class CuentaFueraDelHostException extends RuntimeException {

	/** Un centro de la cuenta: su subdominio y su nombre. */
	public record Centro(String slug, String nombre) {
	}

	private final transient List<Centro> centros;

	public CuentaFueraDelHostException(List<Centro> centros) {
		super("La cuenta no puede operar desde este host");
		this.centros = List.copyOf(centros);
	}

	public List<Centro> centros() {
		return centros;
	}
}
