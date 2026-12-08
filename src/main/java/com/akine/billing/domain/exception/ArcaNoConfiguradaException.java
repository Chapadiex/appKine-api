package com.akine.billing.domain.exception;

/** El centro no tiene ARCA lista para facturar: faltan datos o el certificado no esta vigente (409). */
public class ArcaNoConfiguradaException extends RuntimeException {

	public ArcaNoConfiguradaException() {
		super("El centro no tiene ARCA lista para facturar: revisa Organizacion → ARCA");
	}
}
