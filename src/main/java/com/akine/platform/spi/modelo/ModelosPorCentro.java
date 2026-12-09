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
	 * como {@code funcion}.
	 */
	default ModeloDeLenguaje para(Long organizationId, FuncionDeIa funcion) {
		return para(organizationId);
	}

	/**
	 * Como {@link #para(Long, FuncionDeIa)} para una llamada que es un paso previo de una consulta que se cuenta
	 * con otra llamada (la interpretacion de una pregunta a la biblioteca): sus tokens y su costo se suman, pero no
	 * cuenta como una consulta mas ({@link ObservadorDeConsumoDeIa#registrarPasoPrevio}).
	 */
	default ModeloDeLenguaje paraPasoPrevio(Long organizationId, FuncionDeIa funcion) {
		return para(organizationId, funcion);
	}
}
