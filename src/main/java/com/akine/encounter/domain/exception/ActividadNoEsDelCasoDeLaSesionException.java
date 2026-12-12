package com.akine.encounter.domain.exception;

/**
 * La actividad no existe, es de otro caso que el de la sesion, o ya se saco del caso y la sesion
 * no tenia valor para ella (404, {@code actividad-del-caso-no-accesible}).
 */
public class ActividadNoEsDelCasoDeLaSesionException extends RuntimeException {

	private final long actividadId;

	public ActividadNoEsDelCasoDeLaSesionException(long actividadId) {
		super("La actividad " + actividadId + " no es del caso de la sesion");
		this.actividadId = actividadId;
	}

	public long getActividadId() {
		return actividadId;
	}
}
