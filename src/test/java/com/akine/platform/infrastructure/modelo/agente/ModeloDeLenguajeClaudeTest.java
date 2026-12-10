package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.ConsumoDeIa;
import com.akine.platform.spi.modelo.EstadisticasDeGeneracion;
import com.akine.platform.spi.modelo.ModeloDeLenguaje;
import com.akine.platform.spi.modelo.MensajeChat;
import com.akine.platform.spi.modelo.MensajeChat.Rol;
import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.OpcionesGeneracion;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.Headers;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaRawMessageStreamEvent;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.services.blocking.beta.MessageService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El modelo de lenguaje sobre Claude, con el servicio de mensajes del SDK simulado: nunca llama a Anthropic. */
class ModeloDeLenguajeClaudeTest {

	private static final List<MensajeChat> CONVERSACION = List.of(
			new MensajeChat(Rol.SISTEMA, "Sos un clasificador."),
			new MensajeChat(Rol.USUARIO, "¿cuánto dura la sesión?"));
	private static final OpcionesGeneracion OPCIONES = new OpcionesGeneracion(BigDecimal.ZERO, 160, true);
	private static final Duration PLAZO = Duration.ofSeconds(5);
	private static final String ESQUEMA = """
			{"type":"object","properties":{"sugerencias":{"type":"array","items":{"type":"object",
			 "properties":{"texto":{"type":"string"}},"required":["texto"]}}},"required":["sugerencias"]}""";

	private final MessageService mensajes = mock(MessageService.class);
	private final ModeloDeLenguajeClaude modelo = new ModeloDeLenguajeClaude("claude-sonnet-5-5", "medium", 16000,
			mensajes);

	@Test
	void completar_devuelve_solo_el_texto_sin_el_pensamiento() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta("Hola", "La sesión dura 45 minutos."));

		String texto = modelo.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 300), PLAZO);

		assertThat(texto).isEqualTo("La sesión dura 45 minutos.");
		JsonNode cuerpo = cuerpoEnviado();
		assertThat(cuerpo.path("model").asText()).isEqualTo("claude-sonnet-5-5");
		assertThat(cuerpo.path("system").get(0).path("text").asText()).isEqualTo("Sos un clasificador.");
		assertThat(cuerpo.path("messages")).hasSize(1);
		assertThat(cuerpo.path("messages").get(0).path("role").asText()).isEqualTo("user");
		assertThat(cuerpo.path("thinking").path("type").asText()).isEqualTo("adaptive");
		assertThat(cuerpo.path("output_config").path("effort").asText()).isEqualTo("medium");
		assertThat(cuerpo.has("output_config") && cuerpo.path("output_config").has("format")).isFalse();
	}

	@Test
	void el_bloque_de_sistema_va_con_cache_control_ephemeral_en_completar_y_completar_json() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "{\"sugerencias\":[]}"));

		modelo.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), PLAZO);
		assertThat(cuerpoEnviado().path("system").get(0).path("cache_control").path("type").asText())
				.isEqualTo("ephemeral");

		modelo.completarJson(CONVERSACION, ESQUEMA, OPCIONES, PLAZO);
		JsonNode sistemaConEsquema = cuerpoEnviado().path("system").get(0);
		assertThat(sistemaConEsquema.path("cache_control").path("type").asText()).isEqualTo("ephemeral");

		// Sin esquema el sistema suma la instruccion de JSON, y sigue en un unico bloque cacheado.
		modelo.completarJson(CONVERSACION, null, OPCIONES, PLAZO);
		JsonNode sistemaSinEsquema = cuerpoEnviado().path("system");
		assertThat(sistemaSinEsquema).hasSize(1);
		assertThat(sistemaSinEsquema.get(0).path("cache_control").path("type").asText()).isEqualTo("ephemeral");
		// Sin ttl: rige el de 5 minutos por defecto.
		assertThat(sistemaSinEsquema.get(0).path("cache_control").has("ttl")).isFalse();
	}

	@Test
	void sin_mensaje_de_sistema_no_manda_bloque_system() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "ok"));

		modelo.completar(List.of(new MensajeChat(Rol.USUARIO, "hola")), new OpcionesGeneracion(BigDecimal.ZERO, 100),
				PLAZO);

		assertThat(cuerpoEnviado().has("system")).isFalse();
	}

	@Test
	void nunca_manda_temperature_top_p_ni_top_k_y_deja_margen_para_el_pensamiento() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "ok"));

		modelo.completar(CONVERSACION, new OpcionesGeneracion(new BigDecimal("0.7"), 300), PLAZO);

		JsonNode cuerpo = cuerpoEnviado();
		assertThat(cuerpo.has("temperature")).isFalse();
		assertThat(cuerpo.has("top_p")).isFalse();
		assertThat(cuerpo.has("top_k")).isFalse();
		assertThat(cuerpo.path("max_tokens").asLong()).isEqualTo(300 + ModeloDeLenguajeClaude.MARGEN_DE_PENSAMIENTO);
	}

	@Test
	void el_tope_de_tokens_del_despliegue_manda_sobre_lo_que_pide_la_funcion() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "ok"));

		modelo.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 50_000), PLAZO);

		assertThat(cuerpoEnviado().path("max_tokens").asLong()).isEqualTo(16000);
	}

	@Test
	void completar_en_modo_json_sin_esquema_pide_json_por_instruccion_y_saca_los_cercos() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "```json\n{\"tema\":\"manguito\"}\n```"));

		String json = modelo.completar(CONVERSACION, OPCIONES, PLAZO);

		assertThat(json).isEqualTo("{\"tema\":\"manguito\"}");
		JsonNode cuerpo = cuerpoEnviado();
		assertThat(cuerpo.path("system").get(0).path("text").asText())
				.contains("Sos un clasificador.").contains(ModeloDeLenguajeClaude.INSTRUCCION_JSON);
		assertThat(cuerpo.path("output_config").has("format")).isFalse();
	}

	@Test
	void completar_json_con_esquema_usa_salida_estructurada_con_los_objetos_cerrados() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta("Pienso", "{\"sugerencias\":[]}"));

		String json = modelo.completarJson(CONVERSACION, ESQUEMA, OPCIONES, PLAZO);

		assertThat(json).isEqualTo("{\"sugerencias\":[]}");
		JsonNode formato = cuerpoEnviado().path("output_config").path("format");
		assertThat(formato.path("type").asText()).isEqualTo("json_schema");
		JsonNode esquema = formato.path("schema");
		assertThat(esquema.path("properties").path("sugerencias").path("type").asText()).isEqualTo("array");
		// La salida estructurada exige additionalProperties:false en cada objeto, aunque el esquema no lo diga.
		assertThat(esquema.path("additionalProperties").asBoolean(true)).isFalse();
		assertThat(esquema.path("properties").path("sugerencias").path("items").path("additionalProperties")
				.asBoolean(true)).isFalse();
		assertThat(cuerpoEnviado().path("output_config").path("effort").asText()).isEqualTo("medium");
	}

	@Test
	void respeta_el_plazo_que_le_queda_a_la_funcion() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "ok"));

		modelo.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), Duration.ofSeconds(7));

		ArgumentCaptor<RequestOptions> opciones = ArgumentCaptor.forClass(RequestOptions.class);
		verify(mensajes).create(any(MessageCreateParams.class), opciones.capture());
		assertThat(opciones.getValue().timeout()).get().extracting(t -> t.request()).isEqualTo(Duration.ofSeconds(7));
	}

	@Test
	void los_estados_que_no_se_arreglan_reintentando_son_modelo_no_disponible() {
		for (var error : List.<RuntimeException>of(
				InternalServerException.builder().statusCode(503).headers(Headers.builder().build())
						.body(JsonValue.from("x")).build(),
				InternalServerException.builder().statusCode(500).headers(Headers.builder().build())
						.body(JsonValue.from("x")).build(),
				UnauthorizedException.builder().headers(Headers.builder().build()).body(JsonValue.from("x")).build(),
				RateLimitException.builder().headers(Headers.builder().build()).body(JsonValue.from("x")).build(),
				new AnthropicIoException("sin red"))) {
			when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class))).thenThrow(error);

			assertThatThrownBy(() -> modelo.completar(CONVERSACION, OPCIONES, PLAZO))
					.as(error.getClass().getSimpleName()).isInstanceOf(ModeloNoDisponibleException.class);
			assertThatThrownBy(() -> modelo.completarJson(CONVERSACION, ESQUEMA, OPCIONES, PLAZO))
					.isInstanceOf(ModeloNoDisponibleException.class);
		}
	}

	@Test
	void sin_credito_y_cualquier_otro_400_son_modelo_no_disponible() {
		var sinCredito = BadRequestException.builder().headers(Headers.builder().build())
				.body(JsonValue.from(java.util.Map.of("error", java.util.Map.of("message",
						"Your credit balance is too low to access the Anthropic API."))))
				.build();
		var otro = BadRequestException.builder().headers(Headers.builder().build())
				.body(JsonValue.from("messages: field required")).build();

		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class))).thenThrow(sinCredito);
		// El texto del 400 sin saldo viaja en el mensaje de la excepcion del SDK.
		assertThat(ClaudeProveedor.sinCredito(400, "Your credit balance is too low")).isTrue();

		assertThatThrownBy(() -> modelo.completar(CONVERSACION, OPCIONES, PLAZO))
				.isInstanceOf(ModeloNoDisponibleException.class);

		// Un 400 del pedido tambien llega como no disponible (503 tipado), con el detalle solo en el log.
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class))).thenThrow(otro);
		assertThatThrownBy(() -> modelo.completar(CONVERSACION, OPCIONES, PLAZO))
				.isInstanceOf(ModeloNoDisponibleException.class)
				.hasMessage("El modelo de lenguaje no esta disponible.");
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenThrow(otro);
		assertThatThrownBy(() -> modelo.generar(CONVERSACION, OPCIONES, PLAZO, f -> { }, () -> false))
				.isInstanceOf(ModeloNoDisponibleException.class);
	}

	@Test
	void completar_informa_el_modelo_que_respondio_y_no_el_pedido() throws Exception {
		BetaMessage deOtro = ObjectMappers.jsonMapper().readValue(ObjectMappers.jsonMapper()
				.writeValueAsString(respuesta(null, "ok")).replace("claude-sonnet-5-5", "claude-haiku-5-5"),
				BetaMessage.class);
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(deOtro);
		List<ConsumoDeIa> consumos = new ArrayList<>();

		modelo.observado(consumos::add).completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), PLAZO);

		assertThat(consumos).extracting(ConsumoDeIa::modelo).containsExactly("claude-haiku-5-5");
	}

	@Test
	void generar_cancelado_informa_lo_consumido_con_la_salida_estimada_y_el_modelo_de_la_respuesta() {
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(40, "claude-haiku-5-5"), texto("12345678"),
				texto("90"), fin(3));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		AtomicBoolean cancelado = new AtomicBoolean();
		List<ConsumoDeIa> consumos = new ArrayList<>();

		modelo.observado(consumos::add).generar(CONVERSACION, OPCIONES, PLAZO, f -> cancelado.set(true),
				cancelado::get);

		// 8 caracteres emitidos antes de cortar: 2 tokens estimados.
		assertThat(consumos).containsExactly(new ConsumoDeIa("claude-haiku-5-5", 40, 2, 0, 0));
	}

	@Test
	@SuppressWarnings("unchecked")
	void generar_cortado_por_una_caida_tras_el_inicio_informa_lo_consumido() {
		StreamResponse<BetaRawMessageStreamEvent> flujo = mock(StreamResponse.class);
		when(flujo.stream()).thenReturn(Stream.concat(Stream.of(inicio(25), texto("abcdefghijkl")),
				Stream.<BetaRawMessageStreamEvent>generate(() -> {
					throw new AnthropicIoException("se corto");
				}).limit(1)));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		List<ConsumoDeIa> consumos = new ArrayList<>();

		assertThatThrownBy(() -> modelo.observado(consumos::add).generar(CONVERSACION, OPCIONES, PLAZO, f -> { },
				() -> false)).isInstanceOf(ModeloNoDisponibleException.class);
		assertThat(consumos).containsExactly(new ConsumoDeIa("claude-sonnet-5-5", 25, 3, 0, 0));
	}

	@Test
	void generar_sin_inicio_no_informa_consumo() {
		StreamResponse<BetaRawMessageStreamEvent> vacio = flujo();
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(vacio);
		List<ConsumoDeIa> consumos = new ArrayList<>();

		modelo.observado(consumos::add).generar(CONVERSACION, OPCIONES, PLAZO, f -> { }, () -> false);

		assertThat(consumos).isEmpty();
	}

	@Test
	void generar_emite_los_fragmentos_en_orden_y_devuelve_las_estadisticas() throws Exception {
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(12), texto("La "), texto("sesión "),
				texto("dura 45."), fin(7));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		List<String> fragmentos = new ArrayList<>();

		EstadisticasDeGeneracion estadisticas = modelo.generar(CONVERSACION, OPCIONES, PLAZO, fragmentos::add,
				() -> false);

		assertThat(fragmentos).containsExactly("La ", "sesión ", "dura 45.");
		assertThat(estadisticas.tokensEntrada()).isEqualTo(12);
		assertThat(estadisticas.tokensSalida()).isEqualTo(7);
	}

	@Test
	void generar_tambien_manda_el_sistema_con_cache_control() throws Exception {
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(1), texto("ok"), fin(1));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);

		modelo.generar(CONVERSACION, OPCIONES, PLAZO, f -> { }, () -> false);

		ArgumentCaptor<MessageCreateParams> params = ArgumentCaptor.forClass(MessageCreateParams.class);
		verify(mensajes).createStreaming(params.capture(), any(RequestOptions.class));
		JsonNode cuerpo = ObjectMappers.jsonMapper().readTree(
				ObjectMappers.jsonMapper().writeValueAsString(params.getValue()._body()));
		assertThat(cuerpo.path("system").get(0).path("cache_control").path("type").asText()).isEqualTo("ephemeral");
	}

	@Test
	void generar_corta_cuando_se_cancela_y_cierra_el_flujo() throws Exception {
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(1), texto("uno "), texto("dos "), texto("tres"),
				fin(3));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		AtomicBoolean cancelado = new AtomicBoolean();
		List<String> fragmentos = new ArrayList<>();

		modelo.generar(CONVERSACION, OPCIONES, PLAZO, f -> {
			fragmentos.add(f);
			cancelado.set(true);
		}, cancelado::get);

		assertThat(fragmentos).containsExactly("uno ");
		verify(flujo).close();
	}

	@Test
	void generar_traduce_la_caida_a_modelo_no_disponible() {
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenThrow(InternalServerException.builder().statusCode(529).headers(Headers.builder().build())
						.body(JsonValue.from("x")).build());

		assertThatThrownBy(() -> modelo.generar(CONVERSACION, OPCIONES, PLAZO, f -> { }, () -> false))
				.isInstanceOf(ModeloNoDisponibleException.class);
	}

	@Test
	void informa_los_tokens_reales_en_completar_y_completar_json() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuestaConUso("{\"a\":1}", 100, 20, 700, 30));
		List<ConsumoDeIa> consumos = new ArrayList<>();
		ModeloDeLenguaje observado = modelo.observado(consumos::add);

		observado.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), PLAZO);
		observado.completarJson(CONVERSACION, ESQUEMA, OPCIONES, PLAZO);

		assertThat(consumos).hasSize(2).allSatisfy(c -> assertThat(c)
				.isEqualTo(new ConsumoDeIa("claude-sonnet-5-5", 100, 20, 700, 30)));
	}

	@Test
	void sin_cache_en_el_usage_los_tokens_de_cache_son_cero() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "ok"));
		List<ConsumoDeIa> consumos = new ArrayList<>();

		modelo.observado(consumos::add).completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), PLAZO);

		assertThat(consumos).containsExactly(new ConsumoDeIa("claude-sonnet-5-5", 10, 5, 0, 0));
	}

	@Test
	void generar_informa_al_terminar_con_el_usage_del_stream() throws Exception {
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(12), texto("hola"), fin(7));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		List<ConsumoDeIa> consumos = new ArrayList<>();

		modelo.observado(consumos::add).generar(CONVERSACION, OPCIONES, PLAZO, f -> { }, () -> false);

		assertThat(consumos).containsExactly(new ConsumoDeIa("claude-sonnet-5-5", 12, 7, 0, 0));
	}

	@Test
	void una_falla_del_observador_no_rompe_la_respuesta() throws Exception {
		when(mensajes.create(any(MessageCreateParams.class), any(RequestOptions.class)))
				.thenReturn(respuesta(null, "La respuesta."));
		StreamResponse<BetaRawMessageStreamEvent> flujo = flujo(inicio(1), texto("hola"), fin(2));
		when(mensajes.createStreaming(any(MessageCreateParams.class), any(RequestOptions.class))).thenReturn(flujo);
		ModeloDeLenguaje roto = modelo.observado(c -> {
			throw new IllegalStateException("base caida");
		});

		assertThat(roto.completar(CONVERSACION, new OpcionesGeneracion(BigDecimal.ZERO, 100), PLAZO))
				.isEqualTo("La respuesta.");
		List<String> fragmentos = new ArrayList<>();
		roto.generar(CONVERSACION, OPCIONES, PLAZO, fragmentos::add, () -> false);
		assertThat(fragmentos).containsExactly("hola");
	}

	@Test
	void el_nombre_es_el_modelo_de_la_credencial() {
		assertThat(modelo.nombre()).isEqualTo("claude-sonnet-5-5");
	}

	// ---- ayudas

	private JsonNode cuerpoEnviado() throws Exception {
		ArgumentCaptor<MessageCreateParams> params = ArgumentCaptor.forClass(MessageCreateParams.class);
		verify(mensajes, org.mockito.Mockito.atLeastOnce()).create(params.capture(), any(RequestOptions.class));
		return ObjectMappers.jsonMapper().readTree(
				ObjectMappers.jsonMapper().writeValueAsString(params.getValue()._body()));
	}

	private static BetaMessage respuestaConUso(String texto, long entrada, long salida, long cacheLeida,
			long cacheEscrita) throws Exception {
		return ObjectMappers.jsonMapper().readValue("""
				{"id":"msg_1","type":"message","role":"assistant","model":"claude-sonnet-5-5",
				 "content":[{"type":"text","text":%s}],"stop_reason":"end_turn","stop_sequence":null,
				 "usage":{"input_tokens":%d,"output_tokens":%d,"cache_read_input_tokens":%d,
				          "cache_creation_input_tokens":%d}}"""
				.formatted(ObjectMappers.jsonMapper().writeValueAsString(texto), entrada, salida, cacheLeida,
						cacheEscrita), BetaMessage.class);
	}

	private static BetaMessage respuesta(String pensamiento, String texto) throws Exception {
		String bloques = (pensamiento == null ? ""
				: "{\"type\":\"thinking\",\"thinking\":\"" + pensamiento + "\",\"signature\":\"f\"},")
				+ "{\"type\":\"text\",\"text\":" + ObjectMappers.jsonMapper().writeValueAsString(texto) + "}";
		return ObjectMappers.jsonMapper().readValue("""
				{"id":"msg_1","type":"message","role":"assistant","model":"claude-sonnet-5-5",
				 "content":[%s],"stop_reason":"end_turn","stop_sequence":null,
				 "usage":{"input_tokens":10,"output_tokens":5,"cache_creation_input_tokens":0}}"""
				.formatted(bloques), BetaMessage.class);
	}

	@SuppressWarnings("unchecked")
	private static StreamResponse<BetaRawMessageStreamEvent> flujo(BetaRawMessageStreamEvent... eventos) {
		StreamResponse<BetaRawMessageStreamEvent> flujo = mock(StreamResponse.class);
		when(flujo.stream()).thenReturn(Stream.of(eventos));
		return flujo;
	}

	private static BetaRawMessageStreamEvent evento(String json) {
		try {
			return ObjectMappers.jsonMapper().readValue(json, BetaRawMessageStreamEvent.class);
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static BetaRawMessageStreamEvent inicio(long entrada) {
		return inicio(entrada, "claude-sonnet-5-5");
	}

	private static BetaRawMessageStreamEvent inicio(long entrada, String modelo) {
		return evento("""
				{"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant",
				 "model":"%s","content":[],"stop_reason":null,"stop_sequence":null,
				 "usage":{"input_tokens":%d,"output_tokens":1,"cache_creation_input_tokens":0}}}"""
				.formatted(modelo, entrada));
	}

	private static BetaRawMessageStreamEvent texto(String fragmento) {
		return evento("{\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\""
				+ fragmento + "\"}}");
	}

	private static BetaRawMessageStreamEvent fin(long salida) {
		return evento("""
				{"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},
				 "usage":{"output_tokens":%d}}""".formatted(salida));
	}
}
