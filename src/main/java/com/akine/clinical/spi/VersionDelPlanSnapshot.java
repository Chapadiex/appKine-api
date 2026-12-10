package com.akine.clinical.spi;

import java.time.Instant;

/**
 * Una version del plan de un caso, como marca en la evolucion del paciente.
 *
 * @param motivoModificacion {@code null} en la primera version
 */
public record VersionDelPlanSnapshot(
		int numeroVersion,
		Instant registradaEn,
		Integer frecuenciaSemanal,
		Integer duracionSemanas,
		String motivoModificacion) {
}
