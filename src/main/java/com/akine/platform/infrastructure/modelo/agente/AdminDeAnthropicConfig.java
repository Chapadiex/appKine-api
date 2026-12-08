package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** El cliente de la Admin API existe siempre; sin {@code AKINE_ANTHROPIC_ADMIN_KEY} dice que no esta configurado. */
@Configuration
public class AdminDeAnthropicConfig {

	@Bean
	public AdminDeAnthropic adminDeAnthropic(
			@Value("${akine.anthropic.admin.key:}") String clave,
			@Value("${akine.anthropic.admin.url:https://api.anthropic.com}") String url,
			@Value("${akine.anthropic.admin.plazo-segundos:8}") long plazoSegundos) {
		return new AdminDeAnthropicHttp(url, clave, Duration.ofSeconds(plazoSegundos));
	}
}
