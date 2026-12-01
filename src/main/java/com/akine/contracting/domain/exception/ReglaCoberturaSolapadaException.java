package com.akine.contracting.domain.exception;

/** Ya hay una regla de la misma combinacion (plan, servicio, practica, sede) con vigencia superpuesta. */
public class ReglaCoberturaSolapadaException extends RuntimeException {

	private final long reglaExistenteId;
	private final String periodoExistente;

	public ReglaCoberturaSolapadaException(long reglaExistenteId, String periodoExistente) {
		super("Regla de cobertura solapada con " + reglaExistenteId + " (" + periodoExistente + ")");
		this.reglaExistenteId = reglaExistenteId;
		this.periodoExistente = periodoExistente;
	}

	public long getReglaExistenteId() {
		return reglaExistenteId;
	}

	public String getPeriodoExistente() {
		return periodoExistente;
	}
}
