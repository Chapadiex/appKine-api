package com.akine.platform.spi.modelo.agente;

import java.time.Duration;

/**
 * Proveedores de Claude con la clave de API de un centro, en lugar de la del despliegue. El modelo y el
 * effort se piden por llamada (los resuelve {@code organization.spi.IaDelCentro}); los topes son los del
 * despliegue ({@code akine.asistente.agente.claude.*}).
 */
public interface FabricaDeClaude {

	/**
	 * Un proveedor que responde con esa clave, ese modelo y ese effort. Tiene su propio cliente HTTP: quien
	 * lo pide lo cierra ({@link AutoCloseable#close()}) cuando deja de usarlo.
	 *
	 * @param effort {@code output_config.effort}: low, medium, high, xhigh o max
	 */
	ProveedorDeAgenteConCierre conClave(String claveDeApi, String modelo, String effort);

	/**
	 * Pregunta a Anthropic por ese modelo con esa clave: no genera texto ni consume tokens. Nunca lanza
	 * ni devuelve la clave.
	 */
	VerificacionDeClave verificar(String claveDeApi, String modelo, Duration plazo);

	/** Un {@link ProveedorDeAgente} que hay que cerrar. */
	interface ProveedorDeAgenteConCierre extends ProveedorDeAgente, AutoCloseable {

		@Override
		void close();
	}

	/** @param detalle lo que respondio Anthropic, para el administrador; nunca incluye la clave */
	record VerificacionDeClave(Resultado resultado, String detalle) {

		public enum Resultado {
			/** Anthropic acepto la clave y el modelo esta disponible para ella. */
			VALIDA,
			/** Anthropic no reconoce la clave, o esta revocada (401) o sin permiso (403). */
			RECHAZADA,
			/** La clave es valida pero no tiene acceso al modelo configurado (404). */
			SIN_MODELO,
			/** No se pudo hablar con Anthropic (red, plazo, 429, 5xx): no dice nada de la clave. */
			SIN_RESPUESTA
		}
	}
}
