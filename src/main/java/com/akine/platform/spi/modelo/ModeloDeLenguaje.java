package com.akine.platform.spi.modelo;

import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Puerto del modelo de lenguaje (Claude, con la credencial del centro), compartido por los modulos que lo
 * usan. Cada consumidor lo pide por centro con {@link ModelosPorCentro} y traduce
 * {@link ModeloNoDisponibleException} a su problema tipado.
 */
public interface ModeloDeLenguaje {

	/**
	 * Un modelo que avisa a {@code alConsumir} despues de cada respuesta exitosa, con los tokens reales. Una
	 * falla del aviso no rompe la respuesta. Por defecto, el mismo modelo, que no informa nada.
	 */
	default ModeloDeLenguaje observado(java.util.function.Consumer<ConsumoDeIa> alConsumir) {
		return this;
	}

	/** Nombre del modelo, para dejarlo registrado junto a lo que genero. */
	default String nombre() {
		return "desconocido";
	}

	/**
	 * Respuesta completa.
	 *
	 * @throws ModeloNoDisponibleException si el servidor no responde, responde con error o vence el
	 *         plazo
	 */
	String completar(List<MensajeChat> mensajes, OpcionesGeneracion opciones, Duration plazo);

	/**
	 * Emite fragmentos a medida que llegan; corta si {@code cancelado} pasa a true. Devuelve las
	 * estadisticas que informo el servidor, o {@link EstadisticasDeGeneracion#NINGUNA}.
	 *
	 * @throws ModeloNoDisponibleException si el servidor no responde o vence el plazo
	 */
	EstadisticasDeGeneracion generar(List<MensajeChat> mensajes, OpcionesGeneracion opciones, Duration plazo,
			Consumer<String> alFragmento, BooleanSupplier cancelado);

	/**
	 * El texto que devolvio el modelo en modo JSON, sin validar: puede no ser JSON valido y lo valida
	 * quien lo pide. Con {@code esquemaJson} no nulo se le pasa ese esquema como salida estructurada; nulo,
	 * se le pide solo un objeto JSON.
	 *
	 * @throws ModeloNoDisponibleException si el servidor no responde, responde con error o vence el
	 *         plazo
	 */
	String completarJson(List<MensajeChat> mensajes, String esquemaJson, Duration plazo);

	/**
	 * Como {@link #completarJson(List, String, Duration)}, con la temperatura y el tope de tokens de
	 * {@code opciones} ({@code opciones.json()} se ignora: siempre es modo JSON). Para salidas mas
	 * largas que el objeto corto del asistente, como las sugerencias de evolucion.
	 *
	 * @throws ModeloNoDisponibleException si el servidor no responde, responde con error o vence el
	 *         plazo
	 */
	String completarJson(List<MensajeChat> mensajes, String esquemaJson, OpcionesGeneracion opciones, Duration plazo);
}
