package com.akine.platform.spi.modelo;

import java.math.BigDecimal;

/**
 * Parametros de una llamada al modelo de lenguaje. Con {@code json} el modelo se restringe a devolver un
 * objeto JSON (la interpretacion de la consulta).
 *
 * <p>Claude rechaza {@code temperature}: el adaptador la ignora.
 */
public record OpcionesGeneracion(BigDecimal temperatura, int maxTokens, boolean json) {

	public OpcionesGeneracion(BigDecimal temperatura, int maxTokens) {
		this(temperatura, maxTokens, false);
	}
}
