package com.akine.assistant.infrastructure.proveedor;

import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.assistant.infrastructure.telegram.CifradorDeTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Persistencia del modelo elegido por cada centro. El cifrador no es un bean: es propio de este
 * repositorio, con su proposito, y no se confunde con el de Telegram.
 */
@Configuration
public class ProveedorDelCentroConfig {

	private static final Logger log = LoggerFactory.getLogger(ProveedorDelCentroConfig.class);

	/**
	 * Cifra con {@code AKINE_IA_CLAVE}; sin ella, con el secreto del JWT, que todo despliegue ya tiene
	 * (con aviso: rotar el JWT obligaria a volver a cargar las claves). Sin ninguna, el repositorio
	 * existe pero se niega a guardar una clave.
	 */
	@Bean
	public ProveedoresDeLosCentros proveedoresDeLosCentros(JdbcTemplate jdbc,
			@Value("${akine.asistente.clave-cifrado:}") String clavePropia,
			@Value("${akine.security.jwt.secret:}") String secretoJwt) {
		CifradorDeTokens cifrador;
		if (clavePropia != null && !clavePropia.isBlank()) {
			cifrador = new CifradorDeTokens(clavePropia, "akine-asistente-clave-anthropic");
		}
		else if (secretoJwt != null && !secretoJwt.isBlank()) {
			log.warn("Sin AKINE_IA_CLAVE: las claves de Anthropic de los centros se cifran con el secreto del JWT");
			cifrador = new CifradorDeTokens(secretoJwt, "akine-asistente-clave-anthropic");
		}
		else {
			cifrador = CifradorDeTokens.inutilizable();
		}
		return new JdbcProveedoresDeLosCentros(jdbc, cifrador);
	}
}
