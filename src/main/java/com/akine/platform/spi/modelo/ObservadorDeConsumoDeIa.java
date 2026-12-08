package com.akine.platform.spi.modelo;

/**
 * A quien se le avisa cada vez que una funcion de IA consulto a Claude por un centro: el consumo de tokens
 * (docs/diseno/AKINE-ia-consumo-y-cupo.md). La implementacion real (modulo organization) lo suma por centro,
 * dia, funcion y modelo y estima su costo en dolares.
 *
 * <p>Cada llamada a {@link #registrar} cuenta como <b>una consulta</b>. La implementacion no lanza: perder el
 * registro de un consumo no puede hacer fallar la funcion que ya consulto.
 */
public interface ObservadorDeConsumoDeIa {

	/**
	 * @param funcion            nombre estable de la funcion ({@code asistente}, {@code biblioteca}, ...)
	 * @param modelo             el modelo con el que se consulto
	 * @param tokensEntrada      tokens de entrada que no vinieron de la cache
	 * @param tokensCacheLeida   tokens de entrada leidos de la cache del prompt
	 * @param tokensCacheEscrita tokens de entrada escritos en la cache del prompt
	 */
	void registrar(long organizationId, String funcion, String modelo, long tokensEntrada, long tokensSalida,
			long tokensCacheLeida, long tokensCacheEscrita);

	/**
	 * Como el anterior, sabiendo que parte de {@code tokensCacheEscrita} se escribio con TTL de 1 hora, que
	 * cuesta mas ({@code akine.asistente.cache.ttl}). Quien no estima costos la ignora.
	 */
	default void registrar(long organizationId, String funcion, String modelo, long tokensEntrada, long tokensSalida,
			long tokensCacheLeida, long tokensCacheEscrita, long tokensCacheEscrita1h) {
		registrar(organizationId, funcion, modelo, tokensEntrada, tokensSalida, tokensCacheLeida, tokensCacheEscrita);
	}
}
