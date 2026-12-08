package com.akine.organization.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.util.Map;

/**
 * {@code akine.ia.*} que no son del modelo: precios por modelo (USD por millon de tokens), cupo mensual por
 * defecto y umbral de aviso. Las otras claves de {@code akine.ia} las leen sus servicios con {@code @Value}.
 *
 * @param precios                  por nombre de modelo
 * @param cupoMensualUsdPorDefecto cupo de un centro con IA integrada al que la plataforma no le fijo uno
 * @param avisoPorcentaje          porcentaje del cupo desde el que se avisa
 */
@ConfigurationProperties(prefix = "akine.ia")
public record IaProperties(
		Map<String, Precio> precios,
		@DefaultValue("20") BigDecimal cupoMensualUsdPorDefecto,
		@DefaultValue("80") int avisoPorcentaje) {

	public IaProperties {
		precios = precios == null ? Map.of() : Map.copyOf(precios);
	}

	/** USD por millon de tokens. {@code cacheEscrita} y {@code cacheLeida} sin configurar: 1,25 x y 0,10 x la entrada. */
	public record Precio(BigDecimal entrada, BigDecimal salida, BigDecimal cacheLeida, BigDecimal cacheEscrita) {
	}
}
