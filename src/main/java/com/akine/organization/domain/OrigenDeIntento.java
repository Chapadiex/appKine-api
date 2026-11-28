package com.akine.organization.domain;

/**
 * De donde sale un intento de pago (28/11/2026, tramo B).
 *
 * <ul>
 *   <li>{@link #CENTRO}: lo paga un centro que ya existe, desde Suscripcion (tramo A).</li>
 *   <li>{@link #COMPRA}: compra directa desde la landing ({@code compra_directa}). Nace sin centro;
 *       el centro se crea cuando el pago se aprueba y recien ahi el intento se acredita.</li>
 * </ul>
 */
public enum OrigenDeIntento {
	CENTRO,
	COMPRA
}
