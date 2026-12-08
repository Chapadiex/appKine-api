package com.akine.assistant.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del asistente de datos ({@code akine.asistente.*}). Apagado por defecto: apagado no
 * crea el modelo y toda consulta responde 409 {@code asistente-deshabilitado}.
 *
 * <p>No depende de {@code akine.biblioteca.*}: se prenden por separado.
 */
@ConfigurationProperties(prefix = "akine.asistente")
public record AsistenteProperties(
		@DefaultValue("false") boolean enabled,
		@DefaultValue Modelo modelo,
		@DefaultValue Sql sql,
		@DefaultValue Acciones acciones) {

	/**
	 * Acciones con confirmacion (docs/diseno/AKINE-asistente-acciones.md). Apagadas por defecto, y
	 * ademas exigen {@code asistente:acciones}. {@code vigenciaMinutos}: cuanto vive una propuesta
	 * sin confirmar.
	 */
	public record Acciones(
			@DefaultValue("false") boolean enabled,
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
