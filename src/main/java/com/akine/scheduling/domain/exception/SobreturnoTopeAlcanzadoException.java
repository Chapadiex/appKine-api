package com.akine.scheduling.domain.exception;

/**
 * La franja ya tiene todos los sobreturnos que la sede admite (politica de agenda, V56).
 *
 * <p>Lleva el tope para que la pantalla diga "esta sede admite hasta 2 sobreturnos por horario" o,
 * con tope cero, "esta sede no admite sobreturnos".
 */
public class SobreturnoTopeAlcanzadoException extends RuntimeException {

	private final int tope;

	public SobreturnoTopeAlcanzadoException(int tope) {
		super(tope == 0
				? "La sede no admite sobreturnos"
				: "Ese horario ya tiene los " + tope + " sobreturnos que la sede admite");
		this.tope = tope;
	}

	public int getTope() {
		return tope;
	}
}
