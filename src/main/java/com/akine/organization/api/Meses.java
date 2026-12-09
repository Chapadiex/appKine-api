package com.akine.organization.api;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/** El parametro {@code AAAA-MM} de las pantallas de plataforma. */
final class Meses {

	private Meses() {
	}

	/** {@code null} si no vino; un mes mal formado es {@link IllegalArgumentException} (400). */
	static YearMonth parsear(String valor) {
		if (valor == null || valor.isBlank()) {
			return null;
		}
		try {
			return YearMonth.parse(valor.strip());
		}
		catch (DateTimeParseException e) {
			throw new IllegalArgumentException("Mes mal formado, se espera AAAA-MM: " + valor);
		}
	}
}
