package com.akine.assistant.infrastructure.config;

import com.akine.assistant.domain.TelegramAjustes;
import com.akine.platform.spi.cifrado.CifradorDeSecretos;
import com.akine.platform.spi.cifrado.FabricaDeCifradores;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cableado de la carga por Telegram. El sondeo ({@code SondeoDeTelegram}) existe solo con el
 * interruptor prendido; la API existe siempre y responde 409 apagada.
 */
@Configuration
@EnableConfigurationProperties(TelegramProperties.class)
public class TelegramConfig {

	@Bean
	public TelegramAjustes telegramAjustes(TelegramProperties properties) {
		return new TelegramAjustes(properties.enabled(), properties.urlApp(), properties.maxBytesAudio());
	}

	static final String PROPOSITO = "akine-telegram";

	/**
	 * Sin clave propia se usa el secreto del JWT, que todo despliegue ya tiene. Prendido y sin
	 * ninguna de las dos, no arranca: guardar tokens sin cifrar no es una opcion.
	 */
	@Bean
	public CifradorDeSecretos cifradorDeTokens(TelegramProperties properties, FabricaDeCifradores cifradores,
			@Value("${akine.security.jwt.secret:}") String secretoJwt) {
		String clave = properties.claveCifrado() == null || properties.claveCifrado().isBlank()
				? secretoJwt : properties.claveCifrado();
		if (clave == null || clave.isBlank()) {
			if (properties.enabled()) {
				throw new IllegalStateException(
						"akine.telegram.enabled=true necesita AKINE_TELEGRAM_CLAVE o AKINE_JWT_SECRET para cifrar los tokens");
			}
			return cifradores.inutilizable();
		}
		// Proposito "akine-telegram", sin dato asociado: asi se cifraron los tokens que ya estan guardados.
		return cifradores.para(clave, PROPOSITO);
	}
}
