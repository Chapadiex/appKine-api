package com.akine.organization.application;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/** Estima el costo en dolares de un consumo con los precios configurados ({@code akine.ia.precios}). */
@Component
public class PreciosDeIa {

	private static final BigDecimal MILLON = BigDecimal.valueOf(1_000_000);
	private static final BigDecimal FACTOR_CACHE_ESCRITA = new BigDecimal("1.25");
	private static final BigDecimal FACTOR_CACHE_ESCRITA_1H = new BigDecimal("2");
	private static final BigDecimal FACTOR_CACHE_LEIDA = new BigDecimal("0.10");

	private final IaProperties propiedades;

	public PreciosDeIa(IaProperties propiedades) {
		this.propiedades = propiedades;
	}

	/** @return el costo, o vacio si el modelo no tiene precio configurado */
	public Optional<BigDecimal> costo(String modelo, long entrada, long salida, long cacheLeida, long cacheEscrita) {
		return costo(modelo, entrada, salida, cacheLeida, cacheEscrita, 0);
	}

	/**
	 * @param cacheEscrita1h parte de {@code cacheEscrita} con TTL de 1 hora: se cobra al doble de la entrada;
	 *                       el resto, al precio de escritura de 5 minutos
	 */
	public Optional<BigDecimal> costo(String modelo, long entrada, long salida, long cacheLeida, long cacheEscrita,
			long cacheEscrita1h) {
		IaProperties.Precio p = modelo == null ? null : propiedades.precios().get(modelo);
		if (p == null || p.entrada() == null || p.salida() == null) {
			return Optional.empty();
		}
		BigDecimal leida = p.cacheLeida() != null ? p.cacheLeida() : p.entrada().multiply(FACTOR_CACHE_LEIDA);
		BigDecimal escrita = p.cacheEscrita() != null ? p.cacheEscrita() : p.entrada().multiply(FACTOR_CACHE_ESCRITA);
		BigDecimal total = p.entrada().multiply(BigDecimal.valueOf(entrada))
				.add(p.salida().multiply(BigDecimal.valueOf(salida)))
				.add(leida.multiply(BigDecimal.valueOf(cacheLeida)))
				.add(escrita.multiply(BigDecimal.valueOf(cacheEscrita - cacheEscrita1h)))
				.add(p.entrada().multiply(FACTOR_CACHE_ESCRITA_1H).multiply(BigDecimal.valueOf(cacheEscrita1h)));
		return Optional.of(total.divide(MILLON, 6, RoundingMode.HALF_UP));
	}
}
