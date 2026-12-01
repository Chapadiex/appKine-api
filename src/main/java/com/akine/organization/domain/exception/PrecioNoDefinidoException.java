package com.akine.organization.domain.exception;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;

/**
 * Falta un precio vigente para algo contratado, o el tipo de cambio: sin ellos no se puede cotizar
 * ni cobrar.
 */
public class PrecioNoDefinidoException extends RuntimeException {

	private final ConceptoDePrecio concepto;
	private final String codigo;
	private final CombinacionDeServicios servicios;

	public PrecioNoDefinidoException(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios) {
		super("No hay precio vigente para " + concepto + (codigo == null ? "" : " " + codigo)
				+ (servicios == null ? "" : " " + servicios));
		this.concepto = concepto;
		this.codigo = codigo;
		this.servicios = servicios;
	}

	private PrecioNoDefinidoException(String mensaje) {
		super(mensaje);
		this.concepto = null;
		this.codigo = null;
		this.servicios = null;
	}

	/** Falta el tipo de cambio: los precios estan en dolares y se cobra en pesos. */
	public static PrecioNoDefinidoException sinTipoDeCambio() {
		return new PrecioNoDefinidoException("No hay tipo de cambio vigente");
	}

	/** {@code true} si lo que falta es el tipo de cambio, no un precio. */
	public boolean faltaTipoDeCambio() {
		return concepto == null;
	}

	public ConceptoDePrecio getConcepto() {
		return concepto;
	}

	public String getCodigo() {
		return codigo;
	}

	public CombinacionDeServicios getServicios() {
		return servicios;
	}
}
