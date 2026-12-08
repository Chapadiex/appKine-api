package com.akine.assistant.infrastructure.config;

import com.akine.assistant.domain.AsistenteAjustes;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Cableado del modulo {@code assistant}.
 *
 * <p>El modelo ya no es un bean: cada funcion lo pide por centro ({@code ModelosPorCentro}).
 */
@Configuration
@EnableConfigurationProperties(AsistenteProperties.class)
public class AsistenteConfig {

	@Bean
	public AsistenteAjustes asistenteAjustes(AsistenteProperties properties) {
		return new AsistenteAjustes(properties.enabled(),
				Duration.ofSeconds(properties.modelo().timeoutSegundos()), properties.sql().enabled(),
				properties.acciones().enabled(), Duration.ofMinutes(properties.acciones().vigenciaMinutos()));
	}

	/**
	 * El mismo archivo que mide {@code docs/asistente/evaluacion/evaluar.mjs}: lo que corre es lo que
	 * se midio. Si falta, la aplicacion no arranca.
	 */
	static String leerPrompt(String ruta) {
		try (InputStream entrada = new ClassPathResource(ruta).getInputStream()) {
			return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException("No se pudo leer el prompt del asistente: " + ruta, e);
		}
	}
}
