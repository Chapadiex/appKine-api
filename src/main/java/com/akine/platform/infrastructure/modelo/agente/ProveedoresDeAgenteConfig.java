package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Proveedores del agente del asistente. Existen solo con el asistente prendido; cual se usa lo decide
 * {@code akine.asistente.agente.proveedor}. Sin key de Anthropic el de Claude igual se crea: falla al
 * responder con {@code ModeloNoDisponibleException} y el agente cae al alternativo.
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

	@Bean
	@ConditionalOnProperty(name = "akine.asistente.enabled", havingValue = "true")
	public ClaudeProveedor claudeProveedor(AgenteProperties properties,
			@Value("${akine.asistente.cache.ttl:5m}") String ttlDelCache) {
		return new ClaudeProveedor(properties.claude().apiKey(), properties, ttlDelCache);
	}
}
