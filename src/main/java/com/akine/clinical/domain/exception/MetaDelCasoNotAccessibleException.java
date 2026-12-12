package com.akine.clinical.domain.exception;

/** La meta no existe, se saco, o es de otro caso u organizacion (404). */
public class MetaDelCasoNotAccessibleException extends RuntimeException {

	private final long metaId;

	public MetaDelCasoNotAccessibleException(long metaId) {
		super("No existe una meta accesible con id " + metaId);
		this.metaId = metaId;
	}

	public long getMetaId() {
		return metaId;
	}
}
