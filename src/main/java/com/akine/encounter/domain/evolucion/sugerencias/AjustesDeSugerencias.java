package com.akine.encounter.domain.evolucion.sugerencias;

import java.time.Duration;

/**
 * La configuracion de las sugerencias de evolucion, ya resuelta.
 *
 * @param habilitadas si la biblioteca existe en el despliegue ({@code akine.biblioteca.enabled}): sin
 *                    ella no hay de donde citar
 * @param plazo       cuanto se espera al modelo
 */
public record AjustesDeSugerencias(boolean habilitadas, Duration plazo) {
}
