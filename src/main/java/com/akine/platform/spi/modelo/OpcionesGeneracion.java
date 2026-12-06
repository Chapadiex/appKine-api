package com.akine.platform.spi.modelo;

import java.math.BigDecimal;

/**
 * Parametros de muestreo de una llamada al modelo de lenguaje. Con {@code json} el modelo se
 * restringe a devolver un objeto JSON (la interpretacion de la consulta).
 *
 * <p>El adaptador Ollama usa la ventana comun configurada en el despliegue para evitar recargas;
 * {@code numCtx} se conserva para otros adaptadores y compatibilidad de llamadas.
 */
public record OpcionesGeneracion(BigDecimal temperatura, int maxTokens, boolean json, int numCtx) {

	public static final int NUM_CTX_POR_DEFECTO = 16384;

	public OpcionesGeneracion {
		if (numCtx <= 0) {
			throw new IllegalArgumentException("num_ctx tiene que ser positivo");
		}
	}

	public OpcionesGeneracion(BigDecimal temperatura, int maxTokens, boolean json) {
		this(temperatura, maxTokens, json, NUM_CTX_POR_DEFECTO);
	}

	public OpcionesGeneracion(BigDecimal temperatura, int maxTokens) {
		this(temperatura, maxTokens, false);
	}
}
