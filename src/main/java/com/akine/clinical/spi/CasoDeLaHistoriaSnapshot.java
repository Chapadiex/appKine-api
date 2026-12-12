package com.akine.clinical.spi;

import java.time.Instant;

/**
 * Un caso de una historia, para la pestana Evolucion del paciente.
 *
 * <p>Es contenido clinico (diagnostico y motivo de cierre): quien lo pide ya paso por
 * {@link AccesoClinicoDirectory}.
 *
 * @param estado        {@code ACTIVO} o {@code CERRADO}
 * @param consultorioId la sede de la oferta del caso
 */
public record CasoDeLaHistoriaSnapshot(
		long id,
		int numeroCaso,
		String estado,
		String diagnosticoPresuntivo,
		Instant abiertoEn,
		Instant cerradoEn,
		String motivoCierre,
		long consultorioId) {

	public boolean activo() {
		return "ACTIVO".equals(estado);
	}
}
