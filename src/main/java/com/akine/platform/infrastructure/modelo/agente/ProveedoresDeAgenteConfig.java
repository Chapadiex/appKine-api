package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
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

	/** Existe siempre: sin el asistente prendido nadie la usa para responder, solo para verificar. */
	@Bean
	public FabricaDeClaude fabricaDeClaude(AgenteProperties properties) {
		return new FabricaDeClaudeAnthropic(properties);
	}

	/** Existe siempre: el modelo de cada centro se arma con su credencial, cuando una funcion lo pide. */
	@Bean
	public FabricaDeModelos fabricaDeModelos(AgenteProperties properties) {
		return new FabricaDeModelosClaude(properties);
	}

	@Bean
	@ConditionalOnProperty(name = "akine.asistente.enabled", havingValue = "true")
	public ClaudeProveedor claudeProveedor(AgenteProperties properties) {
		return new ClaudeProveedor(properties);
	}
}
