package com.akine.clinical.domain.exception;

/** La actividad no existe, se saco, o es de otro caso u organizacion (404). */
public class ActividadDelCasoNotAccessibleException extends RuntimeException {

	private final long actividadId;

	public ActividadDelCasoNotAccessibleException(long actividadId) {
		super("No existe una actividad accesible con id " + actividadId);
		this.actividadId = actividadId;
	}

	public long getActividadId() {
		return actividadId;
	}
}
