package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Las fabricas de Claude: el cliente de cada centro se arma con su credencial. El despliegue no tiene una
 * key propia para responder.
 */
@Configuration
@EnableConfigurationProperties(AgenteProperties.class)
public class ProveedoresDeAgenteConfig {

	/** Existe siempre: el modelo de cada centro se arma con su credencial, cuando una funcion lo pide. */
	@Bean
	public FabricaDeModelos fabricaDeModelos(AgenteProperties properties) {
		return new FabricaDeModelosClaude(properties);
	}

	/** Existe siempre: sin el asistente prendido nadie la usa para responder, solo para verificar. */
	@Bean
	public FabricaDeClaude fabricaDeClaude(AgenteProperties properties,
			@Value("${akine.asistente.cache.ttl:5m}") String ttlDelCache) {
		return new FabricaDeClaudeAnthropic(properties, ttlDelCache);
	}
}
