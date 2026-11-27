package com.akine.organization.domain.exception;

import com.akine.organization.domain.ConceptoDePrecio;

/** Falta un precio vigente para algo contratado: sin el, no se puede cotizar ni cobrar. */
public class PrecioNoDefinidoException extends RuntimeException {

	private final ConceptoDePrecio concepto;
	private final String codigo;

	public PrecioNoDefinidoException(ConceptoDePrecio concepto, String codigo) {
		super("No hay precio vigente para " + concepto + (codigo == null ? "" : " " + codigo));
		this.concepto = concepto;
		this.codigo = codigo;
	}

	public ConceptoDePrecio getConcepto() {
		return concepto;
	}

	public String getCodigo() {
		return codigo;
	}
}
