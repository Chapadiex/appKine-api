package com.akine.clinical.domain.exception;

/** Ya hay una meta viva para esa medida y ese lado en el caso (409). Se edita la que esta. */
public class MetaDelCasoDuplicadaException extends RuntimeException {

	private final long metaExistenteId;

	public MetaDelCasoDuplicadaException(long metaExistenteId) {
		super("El caso ya tiene una meta para esa medida y ese lado");
		this.metaExistenteId = metaExistenteId;
	}

	public long getMetaExistenteId() {
		return metaExistenteId;
	}
}
