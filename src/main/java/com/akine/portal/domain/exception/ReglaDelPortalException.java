package com.akine.portal.domain.exception;

import com.akine.platform.spi.problem.ProblemType;

/**
 * Una regla del portal que no se cumple. Lleva su {@code problemType} y su estado, para no tener
 * una clase y un handler por cada uno de los once rechazos del modulo.
 */
public class ReglaDelPortalException extends RuntimeException {

	private final ProblemType tipo;
	private final int status;
	private final String titulo;

	public ReglaDelPortalException(int status, ProblemType tipo, String titulo, String detalle) {
		super(detalle);
		this.status = status;
		this.tipo = tipo;
		this.titulo = titulo;
	}

	public static ReglaDelPortalException conflicto(ProblemType tipo, String titulo, String detalle) {
		return new ReglaDelPortalException(409, tipo, titulo, detalle);
	}

	public ProblemType tipo() {
		return tipo;
	}

	public int status() {
		return status;
	}

	public String titulo() {
		return titulo;
	}
}
