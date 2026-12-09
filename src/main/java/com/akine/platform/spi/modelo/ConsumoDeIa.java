package com.akine.platform.spi.modelo;

/** Los tokens que informo la API en una respuesta; ausentes, cero. */
public record ConsumoDeIa(String modelo, long tokensEntrada, long tokensSalida, long tokensCacheLeida,
		long tokensCacheEscrita) {
}
