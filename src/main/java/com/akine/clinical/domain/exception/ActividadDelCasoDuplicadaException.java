package com.akine.clinical.domain.exception;

/** El caso ya tiene una actividad viva con ese nombre (409). */
public class ActividadDelCasoDuplicadaException extends RuntimeException {

	private final long actividadExistenteId;

	public ActividadDelCasoDuplicadaException(long actividadExistenteId) {
		super("El caso ya tiene una actividad con ese nombre");
		this.actividadExistenteId = actividadExistenteId;
	}

	public long getActividadExistenteId() {
		return actividadExistenteId;
	}
}
