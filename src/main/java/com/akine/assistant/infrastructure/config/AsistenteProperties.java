package com.akine.assistant.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del asistente de datos ({@code akine.asistente.*}). El asistente y sus acciones no
 * tienen interruptor de servidor: los gobierna la funcion de IA {@code ASISTENTE} del centro y los
 * permisos {@code asistente:use} y {@code asistente:acciones}.
 */
@ConfigurationProperties(prefix = "akine.asistente")
public record AsistenteProperties(
		@DefaultValue Modelo modelo,
		@DefaultValue Sql sql,
		@DefaultValue Acciones acciones) {

	/**
	 * Acciones con confirmacion (docs/diseno/AKINE-asistente-acciones.md). Exigen
	 * {@code asistente:acciones}. {@code vigenciaMinutos}: cuanto vive una propuesta
	 * sin confirmar.
	 */
	public record Acciones(
			@DefaultValue("15") int vigenciaMinutos) {
	}

	/**
	 * Consultas libres sobre {@code asistente_sql} (docs/diseno/AKINE-asistente-sql.md). Apagadas por
	 * defecto, y ademas exigen {@code asistente:sql}. {@code limiteFilas}: tope de filas por respuesta;
	 * {@code tiempoMaximoMs}: {@code statement_timeout} de la consulta.
	 */
	public record Sql(
			@DefaultValue("false") boolean enabled,
			@DefaultValue("200") int limiteFilas,
			@DefaultValue("5000") int tiempoMaximoMs) {
	}

	/** {@code timeoutSegundos}: cuanto se espera a Claude por pregunta. */
	public record Modelo(
			@DefaultValue("60") int timeoutSegundos) {
	}
}
