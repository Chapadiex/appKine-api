package com.akine.organization.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Pesos argentinos por dolar con que se cobran los precios (28/11/2026, spec §16). Global y solo
 * insercion: el vigente es el de mayor {@code vigenteDesde <= instante}.
 *
 * @param cargadoPor cuenta de plataforma que lo cargo; {@code null} si es automatico o no se leyo
 * @param origen     a mano por la plataforma o traido de internet (06/12/2026, V79)
 */
public record TipoDeCambio(BigDecimal arsPorUsd, Instant vigenteDesde, Long cargadoPor, Origen origen) {

	/** De donde salio un tipo de cambio. */
	public enum Origen {
		/** Lo cargo una cuenta de plataforma. */
		MANUAL,
		/** Lo trajo el backend del dolar oficial del Banco Nacion (venta). */
		AUTOMATICO
	}

	/** Uno cargado a mano por {@code cargadoPor}. */
	public TipoDeCambio(BigDecimal arsPorUsd, Instant vigenteDesde, Long cargadoPor) {
		this(arsPorUsd, vigenteDesde, cargadoPor, Origen.MANUAL);
	}
}
