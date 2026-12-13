package com.akine.clinical.domain.exception;

/** La medida de la meta no existe o es de otro centro (404). */
public class MedidaDeLaMetaNoAccesibleException extends RuntimeException {

	private final long definicionId;

	public MedidaDeLaMetaNoAccesibleException(long definicionId) {
		super("No existe una medida accesible con id " + definicionId);
		this.definicionId = definicionId;
	}

	public long getDefinicionId() {
		return definicionId;
	}
}
