package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.agente.DefinicionDeHerramienta;
import com.akine.platform.spi.modelo.agente.LlamadaAHerramienta;
import com.akine.platform.spi.modelo.agente.MensajeDelAgente;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import com.akine.platform.spi.modelo.agente.ResultadoDeLlamada;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;
import com.akine.platform.spi.modelo.agente.UsoDelModelo;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaCacheCreation;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaFallbacksParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolSearchToolRegex20251119;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.BetaToolUseBlockParam;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.services.blocking.beta.MessageService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Proveedor del agente sobre la API de mensajes (beta) de Anthropic.
 *
 * <p>El system y las herramientas (en orden alfabetico, con {@code cache_control} en la ultima fija)
 * forman el prefijo cacheado, asi que no cambian entre vueltas. Las diferidas viajan con
 * {@code defer_loading} y no entran en ese prefijo: el modelo las carga con la herramienta de busqueda
 * (regex, del lado del servidor) y la definicion se agrega a la conversacion. Pensamiento adaptativo, {@code effort} de las
 * propiedades y fallback del lado del servidor ({@code fallbacks: "default"}). No manda temperature,
 * top_p, top_k, budget_tokens ni tool_choice forzado: el modelo los rechaza con 400.
 *
 * <p>El turno del modelo se guarda entero en {@link TurnoDelAgente#crudo()} (el {@link BetaMessage},
 * con los bloques de pensamiento y su firma) y se reenvia tal cual en la vuelta siguiente.
 */
public class ClaudeProveedor implements FabricaDeClaude.ProveedorDeAgenteConCierre {

	static final String BETA_FALLBACK = "server-side-fallback-2026-07-01";
	static final String TEXTO_RECHAZO = "No puedo responder eso.";
	static final String SIN_TEXTO = "(sin texto)";
	static final String ADVERTENCIA_CORTADA = TurnoDelAgente.CORTADA;

	static final String TTL_5M = "5m";
	static final String TTL_1H = "1h";

	private static final Logger log = LoggerFactory.getLogger(ClaudeProveedor.class);
	private static final TypeReference<Map<String, Object>> OBJETO = new TypeReference<>() {
	};

	private final AgenteProperties properties;
	private final String modelo;
	private final String effort;
	/** El mismo en los tres puntos de cache: system, ultima herramienta fija e historial. */
	private final BetaCacheControlEphemeral cache;
	private final AnthropicClient client;
	private final MessageService mensajes;

	/** Crea el cliente HTTP solo si hay key: sin ella {@link #responder} falla y el agente cae al alternativo. */
	public ClaudeProveedor(AgenteProperties properties) {
		this(properties.claude().apiKey(), properties);
	}

	/**
	 * Con la clave de un centro en lugar de la del despliegue; vacia, igual que sin key. La clave va
	 * primero para no confundirse con el constructor de tests.
	 */
	ClaudeProveedor(String key, AgenteProperties properties) {
		this(key, properties, TTL_5M);
	}

	/** @param ttl {@code akine.asistente.cache.ttl}: {@code 5m} o {@code 1h} */
	ClaudeProveedor(String key, AgenteProperties properties, String ttl) {
		this(key, properties, properties.claude().modelo(), properties.effort(), ttl);
	}

	/**
	 * Con la clave, el modelo y el effort de un centro (los resuelve {@code IaDelCentro}); los topes
	 * (max_tokens) siguen siendo los del despliegue.
	 */
	ClaudeProveedor(String key, AgenteProperties properties, String modelo, String effort, String ttl) {
		this.properties = properties;
		this.modelo = modelo == null || modelo.isBlank() ? properties.claude().modelo() : modelo.strip();
		this.effort = effort == null || effort.isBlank() ? properties.effort() : effort.strip();
		this.cache = controlDeCache(ttl);
		// Sin reintentos del SDK: el plazo de cada pedido ya es el que le queda a la pregunta, y el
		// agente tiene su propio alternativo.
		this.client = key == null || key.isBlank() ? null
				: AnthropicOkHttpClient.builder().apiKey(key).maxRetries(0).build();
		this.mensajes = client == null ? null : client.beta().messages();
	}

	/** Para tests: un servicio de mensajes armado a mano, sin red. */
	ClaudeProveedor(AgenteProperties properties, MessageService mensajes) {
		this(properties, mensajes, TTL_5M);
	}

	ClaudeProveedor(AgenteProperties properties, MessageService mensajes, String ttl) {
		this.properties = properties;
		this.modelo = properties.claude().modelo();
		this.effort = properties.effort();
		this.cache = controlDeCache(ttl);
		this.client = null;
		this.mensajes = mensajes;
	}

	/**
	 * {@code 5m} (o vacio) no manda {@code ttl}: es el valor por defecto de la API y asi el pedido no
	 * cambia. Cualquier otro valor que no sea {@code 1h} falla al arrancar.
	 */
	static BetaCacheControlEphemeral controlDeCache(String ttl) {
		String valor = ttl == null || ttl.isBlank() ? TTL_5M : ttl.strip().toLowerCase(java.util.Locale.ROOT);
		return switch (valor) {
			case TTL_5M -> BetaCacheControlEphemeral.builder().build();
			case TTL_1H -> BetaCacheControlEphemeral.builder().ttl(BetaCacheControlEphemeral.Ttl.TTL_1H).build();
			default -> throw new IllegalArgumentException(
					"akine.asistente.cache.ttl invalido: '" + ttl + "'. Valores: 5m, 1h.");
		};
	}

	@Override
	public String nombre() {
		return "claude";
	}

	@Override
	public TurnoDelAgente responder(PedidoAlAgente pedido) {
		if (mensajes == null) {
			throw new ModeloNoDisponibleException(
					new IllegalStateException("Falta la key de Anthropic (AKINE_ANTHROPIC_API_KEY)."));
		}
		MessageCreateParams params = parametros(pedido);
		RequestOptions opciones = pedido.plazo() == null ? RequestOptions.none()
				: RequestOptions.builder().timeout(pedido.plazo()).build();
		BetaMessage respuesta;
		try {
			respuesta = mensajes.create(params, opciones);
		} catch (AnthropicServiceException e) {
			int status = e.statusCode();
			if (pasaAlAlternativo(status) || sinCredito(status, e.getMessage())) {
				throw new ModeloNoDisponibleException(e);
			}
			// 400 y demas 4xx: un error del pedido, no una caida. El mensaje del SDK trae el cuerpo del
			// error de la API, nunca la key.
			throw new IllegalStateException("Claude rechazo el pedido (" + status + "): " + e.getMessage(), e);
		} catch (AnthropicIoException | AnthropicRetryableException e) {
			throw new ModeloNoDisponibleException(e);
		}
		return turnoDe(respuesta, effort);
	}

	/**
	 * Sin saldo, Anthropic responde 400 ("Your credit balance is too low..."): no es un error del pedido
	 * sino que Claude no va a responder hasta que se cargue credito. Termina en
	 * {@link ModeloNoDisponibleException}, igual que una caida: no hay otro modelo al que pasar.
	 */
	static boolean sinCredito(int status, String mensaje) {
		return status == 400 && mensaje != null && mensaje.toLowerCase(java.util.Locale.ROOT).contains("credit balance");
	}

	/**
	 * Los estados con los que Claude no va a responder esta consulta: plazo (408), cupo (429), caida (5xx) y
	 * tambien key revocada o sin permiso (401, 403) o modelo inexistente (404), que no se arreglan
	 * reintentando. El 400 queda como error del pedido.
	 */
	static boolean pasaAlAlternativo(int status) {
		return status == 401 || status == 403 || status == 404 || status == 408 || status == 429 || status >= 500;
	}

	@Override
	public void close() {
		if (client != null) {
			client.close();
		}
	}

	/** {@link PedidoAlAgente} a los parametros del SDK. */
	MessageCreateParams parametros(PedidoAlAgente pedido) {
		AgenteProperties.Claude claude = properties.claude();
		MessageCreateParams.Builder b = MessageCreateParams.builder()
				.model(modelo)
				.maxTokens(claude.maxTokens())
				.thinking(BetaThinkingConfigAdaptive.builder().build())
				.outputConfig(BetaOutputConfig.builder()
						.effort(BetaOutputConfig.Effort.of(effort))
						.build())
				.addBeta(BETA_FALLBACK)
				.fallbacks(BetaFallbacksParam.ofDefault())
				// Cacheo automatico: el ultimo bloque cacheable de los mensajes, para que el historial
				// del bucle tambien se lea de cache. Con system y la ultima herramienta son 3 de 4.
				.cacheControl(cache);
		if (pedido.system() != null && !pedido.system().isBlank()) {
			b.system(MessageCreateParams.System.ofBetaTextBlockParams(List.of(BetaTextBlockParam.builder()
					.text(pedido.system())
					.cacheControl(cache)
					.build())));
		}
		List<DefinicionDeHerramienta> herramientas = new ArrayList<>(
				pedido.herramientas() == null ? List.of() : pedido.herramientas());
		herramientas.sort(Comparator.comparing(DefinicionDeHerramienta::nombre));
		agregarHerramientas(b, herramientas, cache);
		for (MensajeDelAgente m : pedido.mensajes()) {
			b.addMessage(mensaje(m));
		}
		return b.build();
	}

	/**
	 * Las herramientas ya ordenadas. La API exige que la de busqueda no sea diferida, que quede al menos
	 * una fija y que una diferida no lleve {@code cache_control}: sin ninguna fija se mandan todas fijas,
	 * y sin ninguna diferida no se agrega la busqueda.
	 */
	private static void agregarHerramientas(MessageCreateParams.Builder b, List<DefinicionDeHerramienta> herramientas,
			BetaCacheControlEphemeral cache) {
		int ultimaFija = -1;
		for (int i = 0; i < herramientas.size(); i++) {
			if (!herramientas.get(i).diferida()) {
				ultimaFija = i;
			}
		}
		boolean hayFijas = ultimaFija >= 0;
		if (!hayFijas) {
			ultimaFija = herramientas.size() - 1;
		} else if (herramientas.stream().anyMatch(DefinicionDeHerramienta::diferida)) {
			// Primera, asi queda dentro del prefijo cacheado.
			b.addTool(BetaToolSearchToolRegex20251119.builder()
					.type(BetaToolSearchToolRegex20251119.Type.TOOL_SEARCH_TOOL_REGEX_20251119)
					.build());
		}
		for (int i = 0; i < herramientas.size(); i++) {
			DefinicionDeHerramienta d = herramientas.get(i);
			b.addTool(herramienta(d, hayFijas && d.diferida(), i == ultimaFija ? cache : null));
		}
	}

	/** La respuesta del SDK a un {@link TurnoDelAgente}. */
	static TurnoDelAgente turnoDe(BetaMessage respuesta, String effort) {
		StringBuilder texto = new StringBuilder();
		List<LlamadaAHerramienta> llamadas = new ArrayList<>();
		for (BetaContentBlock bloque : respuesta.content()) {
			if (bloque.isText()) {
				texto.append(bloque.asText().text());
			} else if (bloque.isToolUse()) {
				BetaToolUseBlock uso = bloque.asToolUse();
				llamadas.add(new LlamadaAHerramienta(uso.id(), uso.name(), json(uso._input())));
			}
		}
		UsoDelModelo uso = uso(respuesta.usage(), respuesta.model().asString(), effort);
		BetaStopReason motivo = respuesta.stopReason().orElse(null);
		// Rechazo y respuesta cortada: crudo null, asi delModelo reenvia solo el texto. Reenviar el
		// mensaje original mandaria tool_use sin su tool_result (400) o el contenido rechazado.
		if (BetaStopReason.REFUSAL.equals(motivo)) {
			return new TurnoDelAgente(TEXTO_RECHAZO, List.of(), null, uso);
		}
		if (BetaStopReason.MAX_TOKENS.equals(motivo)) {
			// La ultima llamada puede haber quedado con la entrada cortada: no se ejecuta ninguna.
			log.warn("Claude corto la respuesta por max_tokens ({} tokens de salida)", uso.salida());
			String parcial = texto.toString().strip();
			return new TurnoDelAgente(parcial.isEmpty() ? ADVERTENCIA_CORTADA : parcial + "\n\n" + ADVERTENCIA_CORTADA,
					List.of(), null, uso);
		}
		if (BetaStopReason.PAUSE_TURN.equals(motivo)) {
			// Solo lo emiten las herramientas del servidor (la busqueda) al agotar sus iteraciones, que no
			// deberia pasar con una sola busqueda por pregunta: se toma como fin de turno.
			log.warn("Claude devolvio pause_turn; se toma como end_turn");
		}
		return new TurnoDelAgente(texto.toString(), llamadas, respuesta, uso);
	}

	private static UsoDelModelo uso(BetaUsage usage, String modelo, String effort) {
		BetaCacheCreation porTtl = usage.cacheCreation().orElse(null);
		UsoDelModelo uso = new UsoDelModelo(usage.inputTokens(), usage.outputTokens(), usage.cacheReadInputTokens().orElse(0L),
				usage.cacheCreationInputTokens().orElse(0L), porTtl == null ? 0L : porTtl.ephemeral5mInputTokens(),
				porTtl == null ? 0L : porTtl.ephemeral1hInputTokens(), modelo, effort);
		// Diagnostico de costo: solo numeros, puede quedar prendido en produccion.
		log.info("DIAG uso claude entrada={} salida={} cacheLeida={} cacheEscrita={}", uso.entrada(), uso.salida(),
				uso.cacheLeida(), uso.cacheEscrita());
		return uso;
	}

	/** @param cache el punto de cache si la herramienta es la ultima fija, o {@code null} */
	private static BetaTool herramienta(DefinicionDeHerramienta d, boolean diferida, BetaCacheControlEphemeral cache) {
		Map<String, Object> esquema = objeto(d.esquemaJson());
		BetaTool.InputSchema.Builder schema = BetaTool.InputSchema.builder();
		for (Map.Entry<String, Object> e : esquema.entrySet()) {
			switch (e.getKey()) {
				case "type" -> {
					// Siempre "object": lo pone el SDK.
				}
				case "properties" -> {
					BetaTool.InputSchema.Properties.Builder props = BetaTool.InputSchema.Properties.builder();
					if (e.getValue() instanceof Map<?, ?> mapa) {
						mapa.forEach((k, v) -> props.putAdditionalProperty(String.valueOf(k), JsonValue.from(v)));
					}
					schema.properties(props.build());
				}
				case "required" -> {
					List<String> requeridos = new ArrayList<>();
					if (e.getValue() instanceof List<?> lista) {
						lista.forEach(v -> requeridos.add(String.valueOf(v)));
					}
					schema.required(requeridos);
				}
				default -> schema.putAdditionalProperty(e.getKey(), JsonValue.from(e.getValue()));
			}
		}
		BetaTool.Builder tool = BetaTool.builder()
				.name(d.nombre())
				.description(d.descripcion())
				.inputSchema(schema.build())
				.strict(admiteStrict(esquema));
		if (diferida) {
			tool.deferLoading(true);
		}
		if (cache != null) {
			tool.cacheControl(cache);
		}
		return tool.build();
	}

	/**
	 * {@code strict} exige {@code additionalProperties:false} y todas las propiedades en {@code required};
	 * un esquema con opcionales va sin strict.
	 */
	static boolean admiteStrict(Map<String, Object> esquema) {
		if (!Boolean.FALSE.equals(esquema.get("additionalProperties"))) {
			return false;
		}
		Object props = esquema.get("properties");
		Set<String> requeridos = new HashSet<>();
		if (esquema.get("required") instanceof List<?> lista) {
			lista.forEach(v -> requeridos.add(String.valueOf(v)));
		}
		if (!(props instanceof Map<?, ?> mapa)) {
			return true;
		}
		return mapa.keySet().stream().allMatch(k -> requeridos.contains(String.valueOf(k)));
	}

	private static BetaMessageParam mensaje(MensajeDelAgente m) {
		return switch (m) {
			case MensajeDelAgente.DelUsuario u -> BetaMessageParam.ofUser(u.texto());
			case MensajeDelAgente.DelModelo dm -> delModelo(dm.turno());
			case MensajeDelAgente.Resultados r -> BetaMessageParam.ofUserOfContentBlockParams(
					r.resultados().stream().map(ClaudeProveedor::resultado).toList());
		};
	}

	/**
	 * Reenvia el {@link BetaMessage} original (con pensamiento y firma) solo si lo produjo este proveedor.
	 * Sin crudo, o con el de otro proveedor (tras un cambio de proveedor), se rearma desde
	 * {@code texto} y {@code llamadas}, para que cada tool_result siga teniendo su tool_use.
	 */
	private static BetaMessageParam delModelo(TurnoDelAgente turno) {
		if (turno.crudo() instanceof BetaMessage original) {
			return original.toParam();
		}
		List<BetaContentBlockParam> bloques = new ArrayList<>();
		if (turno.texto() != null && !turno.texto().isBlank()) {
			bloques.add(BetaContentBlockParam.ofText(turno.texto()));
		}
		for (LlamadaAHerramienta l : turno.llamadas()) {
			BetaToolUseBlockParam.Input.Builder entrada = BetaToolUseBlockParam.Input.builder();
			objeto(l.entradaJson()).forEach((k, v) -> entrada.putAdditionalProperty(k, JsonValue.from(v)));
			bloques.add(BetaContentBlockParam.ofToolUse(BetaToolUseBlockParam.builder()
					.id(l.id())
					.name(l.nombre())
					.input(entrada.build())
					.build()));
		}
		if (bloques.isEmpty()) {
			// La API rechaza un turno del asistente vacio.
			bloques.add(BetaContentBlockParam.ofText(SIN_TEXTO));
		}
		return BetaMessageParam.ofAssistantOfContentBlockParams(bloques);
	}

	private static BetaContentBlockParam resultado(ResultadoDeLlamada r) {
		return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
				.toolUseId(r.llamadaId())
				.content(r.contenidoJson() == null ? "" : r.contenidoJson())
				.isError(r.error())
				.build());
	}

	private static Map<String, Object> objeto(String json) {
		if (json == null || json.isBlank()) {
			return Map.of();
		}
		try {
			return ObjectMappers.jsonMapper().readValue(json, OBJETO);
		} catch (JsonProcessingException e) {
			throw new IllegalArgumentException("Esquema de herramienta invalido: " + e.getOriginalMessage(), e);
		}
	}

	private static String json(JsonValue valor) {
		try {
			return ObjectMappers.jsonMapper().writeValueAsString(valor);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Entrada de herramienta ilegible", e);
		}
	}
}
