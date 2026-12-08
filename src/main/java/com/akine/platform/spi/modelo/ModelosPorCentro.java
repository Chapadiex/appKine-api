package com.akine.platform.spi.modelo;

/**
 * El modelo de lenguaje de cada centro segun su plan (docs/diseno/AKINE-ia-con-key-propia.md). Las funciones de IA
 * (biblioteca, sugerencias de evolucion, dictado) lo piden por centro en cada llamada: no hay un modelo
 * unico por despliegue. Sin respaldo: sin IA o sin credencial utilizable falla.
 */
public interface ModelosPorCentro {

	/**
	 * @throws ModeloSinServicioException si el centro no tiene IA, o no tiene una credencial utilizable
	 */
	ModeloDeLenguaje para(Long organizationId);

	/**
	 * Como {@link #para(Long)}, informando el consumo de cada respuesta a {@link ObservadorDeConsumoDeIa}
	 * como {@code funcion} ({@code biblioteca}, {@code sugerencias} o {@code dictado}).
	 */
	default ModeloDeLenguaje para(Long organizationId, String funcion) {
		return para(organizationId);
	}
}
