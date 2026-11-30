package com.akine.organization.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Pesos argentinos por dolar con que se cobran los precios (28/11/2026, spec §16). Global y solo
 * insercion: el vigente es el de mayor {@code vigenteDesde <= instante}.
 *
 * @param cargadoPor cuenta de plataforma que lo cargo; {@code null} si no se leyo
 */
public record TipoDeCambio(BigDecimal arsPorUsd, Instant vigenteDesde, Long cargadoPor) {
}
