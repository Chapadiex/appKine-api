package com.akine.encounter.domain.evolucion.sugerencias;

import java.time.Duration;

/**
 * La configuracion de las sugerencias de evolucion, ya resuelta.
 *
 * @param habilitadas {@code akine.evolucion.sugerencias.enabled}, {@code akine.evolucion.enabled} y
 *                    {@code akine.biblioteca.enabled} encendidos a la vez
 * @param plazo       cuanto se espera al modelo
 */
public record AjustesDeSugerencias(boolean habilitadas, Duration plazo) {
}
