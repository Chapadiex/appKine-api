package com.akine.resource.domain;

/**
 * Que es una practica del catalogo (V83).
 *
 * <p>{@link #PRACTICA} es lo que se reserva en un turno y se cobra: "Sesion de kinesiologia".
 * {@link #TECNICA} es lo que se aplica dentro de una atencion y se registra como tratamiento
 * realizado, sin tocar el cobro: laser, TENS, masoterapia.
 */
public enum TipoPractica {
	PRACTICA,
	TECNICA
}
