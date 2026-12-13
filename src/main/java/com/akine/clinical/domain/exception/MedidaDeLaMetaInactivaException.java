package com.akine.clinical.domain.exception;

/** La medida de la meta esta dada de baja (409). */
public class MedidaDeLaMetaInactivaException extends RuntimeException {

	private final long definicionId;

	public MedidaDeLaMetaInactivaException(long definicionId) {
		super("La medida " + definicionId + " esta dada de baja");
		this.definicionId = definicionId;
	}

	public long getDefinicionId() {
		return definicionId;
	}
}
