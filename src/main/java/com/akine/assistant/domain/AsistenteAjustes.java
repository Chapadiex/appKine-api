package com.akine.assistant.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * Ajustes del asistente de datos que necesita la aplicacion.
 *
 * @param plazo   cuanto se espera al modelo antes de responder que no esta disponible
 * @param sql     consultas libres sobre {@code asistente_sql} ({@code akine.asistente.sql.enabled}),
 *                apagadas por defecto
 */
public record AsistenteAjustes(Duration plazo, boolean sql, Duration vigenciaDeAccion) {

	public AsistenteAjustes {
		Objects.requireNonNull(plazo, "plazo");
		if (plazo.isNegative() || plazo.isZero()) {
			throw new IllegalArgumentException("El plazo del modelo tiene que ser positivo");
		}
	}
}
