package com.akine.clinical.domain.exception;

/** El caso ya tiene el maximo de actividades vivas (409). Hay que sacar una antes. */
public class ActividadesDelCasoCompletasException extends RuntimeException {

	private final long casoId;

	private final int maximo;

	public ActividadesDelCasoCompletasException(Long casoId, int maximo) {
		super("El caso ya tiene " + maximo + " actividades: saca una antes de agregar otra");
		this.casoId = casoId == null ? 0 : casoId;
		this.maximo = maximo;
	}

	public long getCasoId() {
		return casoId;
	}

	public int getMaximo() {
		return maximo;
	}
}
