package com.akine.offering.domain.exception;

/**
 * La sede ya tiene una práctica de la sede vigente con esa práctica del catálogo (409
 * {@code practica-ya-habilitada-en-sede}).
 *
 * <p>Traduce la violación de {@code uk_oferta_practica_sede} de V83 —{@code UNIQUE
 * (organization_id, consultorio_id, practica_id, deleted_key)}—: la única comprobación sin carrera
 * entre una lectura previa y el INSERT. Una práctica dada de baja no colisiona.
 */
public class PracticaYaHabilitadaEnSedeException extends RuntimeException {

	private final long consultorioId;
	private final long practicaId;

	public PracticaYaHabilitadaEnSedeException(long consultorioId, long practicaId) {
		super("La sede ya tiene esa práctica");
		this.consultorioId = consultorioId;
		this.practicaId = practicaId;
	}

	public long getConsultorioId() {
		return consultorioId;
	}

	public long getPracticaId() {
		return practicaId;
	}
}
