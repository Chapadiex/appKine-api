package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave.Resultado;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/** {@link FabricaDeClaude} sobre el SDK de Anthropic, con la configuracion del agente del despliegue. */
class FabricaDeClaudeAnthropic implements FabricaDeClaude {

	private static final Logger log = LoggerFactory.getLogger(FabricaDeClaudeAnthropic.class);

	private final AgenteProperties properties;

	private final String ttlDelCache;

	FabricaDeClaudeAnthropic(AgenteProperties properties) {
		this(properties, ClaudeProveedor.TTL_5M);
	}

	FabricaDeClaudeAnthropic(AgenteProperties properties, String ttlDelCache) {
		// Se valida al arrancar y no con la primera pregunta de un centro con clave propia.
		ClaudeProveedor.controlDeCache(ttlDelCache);
		this.properties = properties;
		this.ttlDelCache = ttlDelCache;
	}

	@Override
	public String modelo() {
		return properties.claude().modelo();
	}

	@Override
	public ProveedorDeAgenteConCierre conClave(String claveDeApi) {
		return new ClaudeProveedor(claveDeApi, properties, ttlDelCache);
	}

	@Override
	public VerificacionDeClave verificar(String claveDeApi, Duration plazo) {
		if (claveDeApi == null || claveDeApi.isBlank()) {
			return new VerificacionDeClave(Resultado.RECHAZADA, "No hay clave.");
		}
		AnthropicClient cliente = AnthropicOkHttpClient.builder().apiKey(claveDeApi).maxRetries(0).timeout(plazo)
				.build();
		try {
			cliente.models().retrieve(modelo(), RequestOptions.builder().timeout(plazo).build());
			return new VerificacionDeClave(Resultado.VALIDA, "Anthropic aceptó la clave y el modelo " + modelo()
					+ " está disponible.");
		}
		catch (AnthropicServiceException e) {
			return segun(e.statusCode());
		}
		catch (AnthropicIoException | AnthropicRetryableException e) {
			// Sin el mensaje de la excepcion: no trae la clave, pero tampoco hace falta en la respuesta.
			log.info("Verificacion de clave de Anthropic sin respuesta: {}", e.getClass().getSimpleName());
			return new VerificacionDeClave(Resultado.SIN_RESPUESTA,
					"No se pudo hablar con Anthropic. Volvé a intentar en un momento.");
		}
		finally {
			cliente.close();
		}
	}

	VerificacionDeClave segun(int status) {
		return switch (status) {
			case 401 -> new VerificacionDeClave(Resultado.RECHAZADA,
					"Anthropic no reconoce la clave: revisala en Claude Console o creá una nueva.");
			case 403 -> new VerificacionDeClave(Resultado.RECHAZADA,
					"Anthropic reconoce la clave pero no le da permiso: revisá la organización y el rol en Claude Console.");
			case 404 -> new VerificacionDeClave(Resultado.SIN_MODELO,
					"La clave es válida pero no tiene acceso al modelo " + modelo() + ".");
			case 429 -> new VerificacionDeClave(Resultado.SIN_RESPUESTA,
					"Anthropic limitó los pedidos de esta clave (429). Volvé a intentar en un momento.");
			default -> new VerificacionDeClave(Resultado.SIN_RESPUESTA,
					"Anthropic respondió " + status + ". Volvé a intentar en un momento.");
		};
	}
}
