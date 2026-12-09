package com.akine.platform.spi.modelo;

/**
 * Arma el modelo de lenguaje de un centro con su credencial de Anthropic. Existe porque los modulos solo
 * alcanzan a {@code platform} por su {@code spi}: no pueden crear el adaptador. Quien lo usa pide el modelo
 * por centro con {@link ModelosPorCentro}.
 */
public interface FabricaDeModelos {

	/**
	 * Un modelo que responde con esa clave, ese modelo y ese effort. Tiene su propio cliente HTTP: quien lo
	 * pide lo cierra ({@link ModeloDeLenguajeConCierre#close()}) cuando deja de usarlo.
	 *
	 * @param effort {@code output_config.effort}: low, medium, high, xhigh o max
	 */
	ModeloDeLenguajeConCierre conClave(String claveDeApi, String modelo, String effort);

	/** Un {@link ModeloDeLenguaje} que hay que cerrar. */
	interface ModeloDeLenguajeConCierre extends ModeloDeLenguaje, AutoCloseable {

		@Override
		void close();
	}
}
