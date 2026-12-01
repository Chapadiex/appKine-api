package com.akine.contracting.domain.exception;

/** La regla no existe para ese financiador de la organizacion. Se responde 404, nunca 403. */
public class ReglaCoberturaNotAccessibleException extends RuntimeException {

	private final long reglaId;

	public ReglaCoberturaNotAccessibleException(long reglaId) {
		super("Regla de cobertura no accesible: " + reglaId);
		this.reglaId = reglaId;
	}

	public long getReglaId() {
		return reglaId;
	}
}
