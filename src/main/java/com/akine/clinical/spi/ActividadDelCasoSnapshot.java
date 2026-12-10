package com.akine.clinical.spi;

import java.time.Instant;

/**
 * Una actividad del caso tal como la leen otros modulos (V96).
 *
 * @param viva {@code false} si se saco del caso: sus valores en las sesiones se conservan
 */
public record ActividadDelCasoSnapshot(
		long id,
		long casoId,
		String nombre,
		int orden,
		boolean viva,
		Instant creadaEn) {
}
