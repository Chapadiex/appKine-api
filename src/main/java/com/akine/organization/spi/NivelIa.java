package com.akine.organization.spi;

/** Nivel de IA de un centro, derivado de sus adicionales (06/12/2026). */
public enum NivelIa {
	/** Sin IA. */
	NINGUNA,
	/** IA con la key del centro ({@link Adicional#IA_PROPIA}). */
	PROPIA,
	/** IA integrada de AKINE ({@link Adicional#IA}). */
	INTEGRADA
}
