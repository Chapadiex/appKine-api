package com.akine.platform.spi.modelo.agente;

/**
 * Tokens consumidos en un turno.
 *
 * @param cacheEscrita tokens escritos en la cache del prompt (se cobran mas que la entrada comun)
 * @param modelo       el modelo que respondio; {@code null} si el proveedor no lo informa
 */
public record UsoDelModelo(long entrada, long salida, long cacheLeida, long cacheEscrita, String modelo) {

	public UsoDelModelo(long entrada, long salida, long cacheLeida) {
		this(entrada, salida, cacheLeida, 0, null);
	}
}
