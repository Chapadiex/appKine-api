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
 * @param zona          la zona del caso (V93); {@code null} si no tiene
 * @param lateralidad   el lado del caso; {@code null} si no tiene
 */
public record CasoDeLaHistoriaSnapshot(
		long id,
		int numeroCaso,
		String estado,
		String diagnosticoPresuntivo,
		Instant abiertoEn,
		Instant cerradoEn,
		String motivoCierre,
		long consultorioId,
		ZonaCorporal zona,
		LadoDelCaso lateralidad) {

	/** Sin zona ni lado: los caminos anteriores a V93. */
	@SuppressWarnings("checkstyle:ParameterNumber")
	public CasoDeLaHistoriaSnapshot(long id, int numeroCaso, String estado, String diagnosticoPresuntivo,
			Instant abiertoEn, Instant cerradoEn, String motivoCierre, long consultorioId) {
		this(id, numeroCaso, estado, diagnosticoPresuntivo, abiertoEn, cerradoEn, motivoCierre, consultorioId,
				null, null);
	}

	public boolean activo() {
		return "ACTIVO".equals(estado);
	}
}
