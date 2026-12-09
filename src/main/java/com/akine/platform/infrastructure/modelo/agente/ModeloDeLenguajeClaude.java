package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.ConsumoDeIa;
import com.akine.platform.spi.modelo.EstadisticasDeGeneracion;
import com.akine.platform.spi.modelo.ModeloDeLenguaje;
import com.akine.platform.spi.modelo.FabricaDeModelos.ModeloDeLenguajeConCierre;
import com.akine.platform.spi.modelo.MensajeChat;
import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.OpcionesGeneracion;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaFallbacksParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaRawMessageStreamEvent;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.services.blocking.beta.MessageService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * {@link com.akine.platform.spi.modelo.ModeloDeLenguaje} sobre la API de mensajes (beta) de Anthropic, con la
 * credencial de un centro (docs/diseno/AKINE-ia-con-key-propia.md). Reemplaza al modelo local en la
 * consulta de la biblioteca, las sugerencias de evolucion y el dictado.
 *
 * <p>Pensamiento adaptativo y {@code effort} de la credencial; fallback del lado del servidor, igual que el
 * agente. No manda temperature, top_p ni top_k: el modelo los rechaza con 400, asi que la temperatura de
 * {@link OpcionesGeneracion} se ignora. Sin reintentos del SDK: el plazo de cada llamada ya es lo que le
 * queda a la funcion. La salida estructurada va por {@code output_config.format}.
 *
 * <p>El pensamiento cuenta contra {@code max_tokens}: se le suma un margen al tope que pide la funcion.
 */
public class ModeloDeLenguajeClaude implements ModeloDeLenguajeConCierre {

	private static final Logger log = LoggerFactory.getLogger(ModeloDeLenguajeClaude.class);

	/** Tokens que se le suman al tope de la funcion para el pensamiento adaptativo. */
	static final long MARGEN_DE_PENSAMIENTO = 8000;
	static final String INSTRUCCION_JSON = "Respondé únicamente con un objeto JSON válido, sin texto antes ni "
			+ "después y sin bloques de código.";

	private static final TypeReference<Map<String, Object>> OBJETO = new TypeReference<>() {
	};

	private final String modelo;
	private final String effort;
	private final long maxTokensTope;
	private final AnthropicClient client;
	private final MessageService mensajes;
	private final Consumer<ConsumoDeIa> alConsumir;

	/** Con cliente HTTP propio; {@link #close()} lo cierra. */
	public ModeloDeLenguajeClaude(String claveDeApi, String modelo, String effort, long maxTokensTope) {
		this.modelo = modelo;
		this.effort = effort;
		this.maxTokensTope = maxTokensTope;
		this.client = AnthropicOkHttpClient.builder().apiKey(claveDeApi).maxRetries(0).build();
		this.mensajes = client.beta().messages();
		this.alConsumir = null;
	}

	/** Para tests: un servicio de mensajes armado a mano, sin red. */
	ModeloDeLenguajeClaude(String modelo, String effort, long maxTokensTope, MessageService mensajes) {
		this.modelo = modelo;
		this.effort = effort;
		this.maxTokensTope = maxTokensTope;
		this.client = null;
		this.mensajes = mensajes;
		this.alConsumir = null;
	}

	/** Una vista sobre el mismo cliente que avisa el consumo; no lo cierra. */
	private ModeloDeLenguajeClaude(ModeloDeLenguajeClaude base, Consumer<ConsumoDeIa> alConsumir) {
		this.modelo = base.modelo;
		this.effort = base.effort;
		this.maxTokensTope = base.maxTokensTope;
		this.client = null;
		this.mensajes = base.mensajes;
		this.alConsumir = alConsumir;
	}

	@Override
	public ModeloDeLenguaje observado(Consumer<ConsumoDeIa> alConsumir) {
		return new ModeloDeLenguajeClaude(this, alConsumir);
	}

	private void informar(String modeloRespuesta, long entrada, long salida, long cacheLeida, long cacheEscrita) {
		if (alConsumir == null) {
			return;
		}
		try {
			alConsumir.accept(new ConsumoDeIa(modeloRespuesta, entrada, salida, cacheLeida, cacheEscrita));
		}
		catch (RuntimeException e) {
			log.warn("El aviso del consumo de IA fallo: {}", e.getClass().getSimpleName());
		}
	}

	private void informar(BetaMessage respuesta) {
		var u = respuesta.usage();
		informar(modeloDe(respuesta), u.inputTokens(), u.outputTokens(), u.cacheReadInputTokens().orElse(0L),
				u.cacheCreationInputTokens().orElse(0L));
	}

	/**
	 * El modelo que respondio, que con el fallback del servidor puede no ser el pedido: es el que se cobra. Si la
	 * respuesta no lo trae, el pedido.
	 */
	private String modeloDe(BetaMessage respuesta) {
		try {
			String respondio = respuesta.model().asString();
			return respondio == null || respondio.isBlank() ? modelo : respondio;
		}
		catch (RuntimeException e) {
			return modelo;
		}
	}

	/** Tokens de salida estimados por lo emitido (unos 4 caracteres por token), si no llego el usage final. */
	static long salidaEstimada(long caracteresEmitidos) {
		return (caracteresEmitidos + 3) / 4;
	}

	@Override
	public String nombre() {
		return modelo;
	}

	@Override
	public String completar(List<MensajeChat> conversacion, OpcionesGeneracion opciones, Duration plazo) {
		MessageCreateParams params = parametros(conversacion, opciones, null, opciones.json());
		BetaMessage respuesta = crear(params, plazo);
		String texto = texto(respuesta);
		informar(respuesta);
		return opciones.json() ? soloJson(texto) : texto;
	}

	/**
	 * El consumo se informa siempre que haya llegado {@code message_start}, tambien si se cancela o se corta con
	 * una excepcion: lo que Anthropic ya facturo cuenta para el cupo. Sin {@code message_delta} la salida se
	 * estima por el texto emitido.
	 */
	@Override
	public EstadisticasDeGeneracion generar(List<MensajeChat> conversacion, OpcionesGeneracion opciones,
			Duration plazo, Consumer<String> alFragmento, BooleanSupplier cancelado) {
		MessageCreateParams params = parametros(conversacion, opciones, null, false);
		String modeloRespuesta = modelo;
		long entrada = 0;
		long salida = 0;
		long cacheLeida = 0;
		long cacheEscrita = 0;
		long caracteres = 0;
		boolean iniciado = false;
		boolean completo = false;
		long inicio = System.nanoTime();
		StreamResponse<BetaRawMessageStreamEvent> flujo;
		try {
			flujo = mensajes.createStreaming(params, opciones(plazo));
		}
		catch (AnthropicServiceException e) {
			throw traducir(e);
		}
		catch (AnthropicIoException | AnthropicRetryableException e) {
			throw new ModeloNoDisponibleException(e);
		}
		try (flujo) {
			for (BetaRawMessageStreamEvent evento : (Iterable<BetaRawMessageStreamEvent>) flujo.stream()::iterator) {
				if (cancelado.getAsBoolean()) {
					break;
				}
				if (evento.isContentBlockDelta()) {
					var delta = evento.asContentBlockDelta().delta();
					if (delta.isText() && !delta.asText().text().isEmpty()) {
						caracteres += delta.asText().text().length();
						alFragmento.accept(delta.asText().text());
					}
				}
				else if (evento.isMessageStart()) {
					var mensaje = evento.asMessageStart().message();
					var u = mensaje.usage();
					modeloRespuesta = modeloDe(mensaje);
					entrada = u.inputTokens();
					salida = u.outputTokens();
					cacheLeida = u.cacheReadInputTokens().orElse(0L);
					cacheEscrita = u.cacheCreationInputTokens().orElse(0L);
					iniciado = true;
				}
				else if (evento.isMessageDelta()) {
					var u = evento.asMessageDelta().usage();
					salida = u.outputTokens();
					entrada = u.inputTokens().orElse(entrada);
					cacheLeida = u.cacheReadInputTokens().orElse(cacheLeida);
					cacheEscrita = u.cacheCreationInputTokens().orElse(cacheEscrita);
					completo = true;
				}
			}
		}
		catch (AnthropicServiceException e) {
			throw traducir(e);
		}
		catch (AnthropicIoException | AnthropicRetryableException e) {
			throw new ModeloNoDisponibleException(e);
		}
		finally {
			if (!completo) {
				salida = Math.max(salida, salidaEstimada(caracteres));
			}
			if (iniciado || completo) {
				informar(modeloRespuesta, entrada, salida, cacheLeida, cacheEscrita);
			}
		}
		return new EstadisticasDeGeneracion(entrada, 0, salida, System.nanoTime() - inicio);
	}

	@Override
	public String completarJson(List<MensajeChat> conversacion, String esquemaJson, Duration plazo) {
		return completarJson(conversacion, esquemaJson, new OpcionesGeneracion(null, 1024, true), plazo);
	}

	@Override
	public String completarJson(List<MensajeChat> conversacion, String esquemaJson, OpcionesGeneracion opciones,
			Duration plazo) {
		MessageCreateParams params = parametros(conversacion, opciones, esquemaJson, true);
		BetaMessage respuesta = crear(params, plazo);
		informar(respuesta);
		return soloJson(texto(respuesta));
	}

	@Override
	public void close() {
		if (client != null) {
			client.close();
		}
	}

	private BetaMessage crear(MessageCreateParams params, Duration plazo) {
		try {
			return mensajes.create(params, opciones(plazo));
		}
		catch (AnthropicServiceException e) {
			throw traducir(e);
		}
		catch (AnthropicIoException | AnthropicRetryableException e) {
			throw new ModeloNoDisponibleException(e);
		}
	}

	/**
	 * Todo error de Claude (4xx o 5xx) es "no disponible", para que cada funcion lo devuelva como su 503 tipado. Un
	 * 4xx que no es de saldo ni de credencial es un error del pedido: su detalle va solo al log. El mensaje del SDK
	 * trae el cuerpo del error de la API, nunca la clave.
	 */
	private static ModeloNoDisponibleException traducir(AnthropicServiceException e) {
		int status = e.statusCode();
		if (!ClaudeProveedor.noDisponible(status) && !ClaudeProveedor.sinCredito(status, e.getMessage())) {
			log.warn("Claude rechazo el pedido ({}): {}", status, e.getMessage());
		}
		return new ModeloNoDisponibleException(e);
	}

	private static RequestOptions opciones(Duration plazo) {
		return plazo == null ? RequestOptions.none() : RequestOptions.builder().timeout(plazo).build();
	}

	/**
	 * @param esquemaJson esquema de la salida estructurada, o {@code null}
	 * @param json        la salida es un objeto JSON: con esquema va estructurada; sin esquema, por instruccion
	 */
	MessageCreateParams parametros(List<MensajeChat> conversacion, OpcionesGeneracion opciones, String esquemaJson,
			boolean json) {
		long tope = Math.min(maxTokensTope, Math.max(opciones.maxTokens(), 1) + MARGEN_DE_PENSAMIENTO);
		BetaOutputConfig.Builder salida = BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(effort));
		if (json && esquemaJson != null && !esquemaJson.isBlank()) {
			salida.format(formato(esquemaJson));
		}
		MessageCreateParams.Builder b = MessageCreateParams.builder()
				.model(modelo)
				.maxTokens(tope)
				.thinking(BetaThinkingConfigAdaptive.builder().build())
				.outputConfig(salida.build())
				.addBeta(ClaudeProveedor.BETA_FALLBACK)
				.fallbacks(BetaFallbacksParam.ofDefault());
		StringBuilder sistema = new StringBuilder();
		for (MensajeChat m : conversacion) {
			if (m.rol() == MensajeChat.Rol.SISTEMA) {
				sistema.append(sistema.isEmpty() ? "" : "\n\n").append(m.texto());
			}
		}
		if (json && (esquemaJson == null || esquemaJson.isBlank())) {
			sistema.append(sistema.isEmpty() ? "" : "\n\n").append(INSTRUCCION_JSON);
		}
		if (!sistema.isEmpty()) {
			b.system(MessageCreateParams.System.ofBetaTextBlockParams(List.of(BetaTextBlockParam.builder()
					.text(sistema.toString()).cacheControl(BetaCacheControlEphemeral.builder().build()).build())));
		}
		for (MensajeChat m : conversacion) {
			switch (m.rol()) {
				case USUARIO -> b.addMessage(BetaMessageParam.ofUser(m.texto()));
				case ASISTENTE -> b.addMessage(BetaMessageParam.ofAssistant(m.texto()));
				case SISTEMA -> {
					// Ya va en el system.
				}
			}
		}
		return b.build();
	}

	/** La salida estructurada exige {@code additionalProperties:false} en cada objeto: se completa. */
	static BetaJsonOutputFormat formato(String esquemaJson) {
		Map<String, Object> esquema = cerrarObjetos(leer(esquemaJson));
		BetaJsonOutputFormat.Schema.Builder schema = BetaJsonOutputFormat.Schema.builder();
		esquema.forEach((k, v) -> schema.putAdditionalProperty(k, JsonValue.from(v)));
		return BetaJsonOutputFormat.builder().schema(schema.build()).build();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> cerrarObjetos(Map<String, Object> nodo) {
		Map<String, Object> copia = new LinkedHashMap<>();
		nodo.forEach((k, v) -> copia.put(k, cerrar(v)));
		if ("object".equals(copia.get("type")) && !copia.containsKey("additionalProperties")) {
			copia.put("additionalProperties", false);
		}
		return copia;
	}

	@SuppressWarnings("unchecked")
	private static Object cerrar(Object valor) {
		if (valor instanceof Map<?, ?> mapa) {
			return cerrarObjetos((Map<String, Object>) mapa);
		}
		if (valor instanceof List<?> lista) {
			List<Object> copia = new ArrayList<>();
			lista.forEach(v -> copia.add(cerrar(v)));
			return copia;
		}
		return valor;
	}

	private static Map<String, Object> leer(String json) {
		try {
			return ObjectMappers.jsonMapper().readValue(json, OBJETO);
		}
		catch (JsonProcessingException e) {
			throw new IllegalArgumentException("Esquema de salida invalido: " + e.getOriginalMessage(), e);
		}
	}

	/** Solo los bloques de texto: el pensamiento no es parte de la respuesta. */
	static String texto(BetaMessage respuesta) {
		StringBuilder texto = new StringBuilder();
		for (BetaContentBlock bloque : respuesta.content()) {
			if (bloque.isText()) {
				texto.append(bloque.asText().text());
			}
		}
		return texto.toString();
	}

	/** El objeto JSON de la respuesta, sin cercos de codigo ni texto alrededor; si no hay llaves, el texto tal cual. */
	static String soloJson(String texto) {
		int desde = texto.indexOf('{');
		int hasta = texto.lastIndexOf('}');
		return desde >= 0 && hasta > desde ? texto.substring(desde, hasta + 1) : texto.strip();
	}
}
