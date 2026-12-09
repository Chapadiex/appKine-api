package com.akine.platform.spi.modelo.agente;

/**
 * Consumo de un turno del modelo, en tokens.
 *
 * @param entrada         tokens de entrada sin cache
 * @param salida          tokens de salida
 * @param cacheLeida      tokens de entrada leidos de cache
 * @param cacheEscrita    tokens de entrada escritos en cache (todos los TTL); 0 si el proveedor no cachea
 * @param cacheEscrita5m  parte de {@code cacheEscrita} con TTL de 5 minutos; 0 si el proveedor no la desglosa
 * @param cacheEscrita1h  parte de {@code cacheEscrita} con TTL de 1 hora; 0 si el proveedor no la desglosa
 * @param modelo          el modelo que respondio el turno; {@code null} si el proveedor no lo informa
 * @param variante        ajuste propio del proveedor que cambia el consumo (en Claude, el effort); puede
 *                        ser nulo cuando el proveedor no tiene uno
 */
public record UsoDelModelo(long entrada, long salida, long cacheLeida, long cacheEscrita, long cacheEscrita5m,
		long cacheEscrita1h, String modelo, String variante) {

	public UsoDelModelo(long entrada, long salida, long cacheLeida) {
		this(entrada, salida, cacheLeida, 0, 0, 0, null, null);
	}
}
