package com.akine.encounter.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code akine.evolucion.sugerencias.*}: las sugerencias de evolucion de M31 fase 2. Funcionan si la
 * biblioteca existe en el despliegue ({@code akine.biblioteca.enabled}) y el centro las tiene
 * prendidas.
 */
@ConfigurationProperties(prefix = "akine.evolucion.sugerencias")
public record SugerenciasProperties(
		@DefaultValue Modelo modelo) {

	/**
	 * {@code plazoSegundos}: 50, debajo de los 60 s con que el nginx del frontend corta {@code /api/}
	 * (diseno §5.4). El modelo y su credencial son los del plan del centro, no se configuran aca.
	 */
	public record Modelo(
			@DefaultValue("50") int plazoSegundos) {
	}
}
