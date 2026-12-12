package com.akine.encounter.domain.exception;

/**
 * La historia clinica no existe o es de otra organizacion. Responde 404: un 403 confirmaria que
 * existe.
 */
public class HistoriaNoAccesibleException extends RuntimeException {

	private final long historiaClinicaId;

	public HistoriaNoAccesibleException(long historiaClinicaId) {
		super("La historia clinica " + historiaClinicaId + " no existe en la organizacion");
		this.historiaClinicaId = historiaClinicaId;
	}

	public long getHistoriaClinicaId() {
		return historiaClinicaId;
	}
}
