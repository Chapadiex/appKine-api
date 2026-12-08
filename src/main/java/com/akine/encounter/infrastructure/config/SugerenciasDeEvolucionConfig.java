package com.akine.encounter.infrastructure.config;

import com.akine.encounter.domain.evolucion.sugerencias.AjustesDeSugerencias;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Cableado de las sugerencias de evolucion (M31 fase 2). El modelo ya no es un bean: se pide por centro en
 * cada llamada ({@code ModelosPorCentro}), con la credencial de su plan.
 */
@Configuration
@EnableConfigurationProperties(SugerenciasProperties.class)
public class SugerenciasDeEvolucionConfig {

	@Bean
	AjustesDeSugerencias ajustesDeSugerencias(
			SugerenciasProperties properties,
			@Value("${akine.evolucion.enabled:false}") boolean evolucion,
			@Value("${akine.biblioteca.enabled:false}") boolean biblioteca) {
		return new AjustesDeSugerencias(properties.enabled() && evolucion && biblioteca,
				Duration.ofSeconds(properties.modelo().plazoSegundos()));
	}
}
