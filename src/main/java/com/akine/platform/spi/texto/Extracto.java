package com.akine.platform.spi.texto;

/** El recorte con el que se muestra un pasaje de la bibliografia como fuente de una respuesta. */
public final class Extracto {

	public static final int MAXIMO = 300;

	private Extracto() {
	}

	/** Los primeros {@link #MAXIMO} caracteres. */
	public static String de(String texto) {
		return primeros(texto, MAXIMO);
	}

	/** Hasta {@code n} caracteres del principio, sin partir un par sustituto en el corte. */
	public static String primeros(String texto, int n) {
		if (texto.length() <= n) {
			return texto;
		}
		int fin = Character.isHighSurrogate(texto.charAt(n - 1)) ? n - 1 : n;
		return texto.substring(0, fin);
	}
}
