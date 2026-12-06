package com.akine.organization.spi;

/** Se pidieron la IA integrada y la IA con key propia a la vez (400 ia-niveles-excluyentes). */
public class NivelesDeIaExcluyentesException extends RuntimeException {

	public NivelesDeIaExcluyentesException() {
		super("La IA integrada y la IA con tu key son excluyentes: elegí una sola");
	}
}
