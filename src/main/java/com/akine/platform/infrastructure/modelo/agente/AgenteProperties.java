package com.akine.platform.infrastructure.modelo.agente;

import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del agente del asistente ({@code akine.asistente.agente.*}).
 *
 * @param proveedor          {@code claude} o {@code prueba}
 * @param effort             {@code output_config.effort} de Claude: low, medium, high, xhigh o max
 * @param maxVueltas         tope de turnos del modelo por pregunta
 * @param plazoTotalSegundos tope de tiempo de toda la pregunta
 */
@ConfigurationProperties(prefix = "akine.asistente.agente")
public record AgenteProperties(
		@DefaultValue("claude") String proveedor,
		@DefaultValue("medium") String effort,
		@DefaultValue("8") int maxVueltas,
		@DefaultValue("30") int plazoTotalSegundos,
		@DefaultValue Claude claude) {

	/** Valores de {@code output_config.effort} que acepta la API. */
	public static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");

	public AgenteProperties {
		effort = effort == null || effort.isBlank() ? "medium" : effort.strip().toLowerCase(Locale.ROOT);
		if (!EFFORTS.contains(effort)) {
			// Falla al arrancar: un typo no debe llegar a la API como 400 en cada pregunta.
			throw new IllegalArgumentException("akine.asistente.agente.effort invalido: '" + effort
					+ "'. Valores: low, medium, high, xhigh, max.");
		}
		claude = claude == null ? new Claude(null, 16000) : claude;
	}

	/** API de Anthropic. La key la pone cada centro (o la plataforma), no el despliegue. */
	public record Claude(
			@DefaultValue("claude-opus-5-5") String modelo,
			@DefaultValue("16000") long maxTokens) {

		public Claude {
			modelo = modelo == null || modelo.isBlank() ? "claude-opus-5-5" : modelo;
		}
	}
}
