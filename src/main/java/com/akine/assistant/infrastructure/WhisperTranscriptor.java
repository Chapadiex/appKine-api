package com.akine.assistant.infrastructure;

import com.akine.assistant.domain.ContextoDeDictado;
import com.akine.assistant.domain.exception.DictadoInvalidoException;
import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.assistant.domain.port.Transcriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Transcriptor sobre un servidor Whisper local con la API de OpenAI
 * ({@code POST {url}/v1/audio/transcriptions}, multipart). La implementan speaches
 * (faster-whisper) y otros servidores; el del compose es speaches.
 *
 * <p>Se manda el idioma fijo y un {@code prompt} con vocabulario de kinesiologia, que Whisper usa
 * como contexto para escribir bien esos terminos. No registra el audio ni el texto.
 */
public class WhisperTranscriptor implements Transcriptor {

	private static final Logger log = LoggerFactory.getLogger(WhisperTranscriptor.class);

	/**
	 * Lo unico que se acepta como tipo de la parte del audio. Viene del navegador: sin esto un salto
	 * de linea podria agregar cabeceras o partes al cuerpo que se arma a mano.
	 */
	private static final java.util.regex.Pattern TIPO_MIME =
			java.util.regex.Pattern.compile("[a-z0-9][a-z0-9.+-]*/[a-z0-9][a-z0-9.+-]*");

	/**
	 * Whisper atiende como mucho 224 tokens de prompt y, si se pasa, descarta el principio. No hay tokenizador
	 * en el servidor: se aproxima con 3 caracteres por token, que es conservador para castellano
	 * (suele andar en 3 a 4), y el tope queda en 672 caracteres.
	 */
	static final int TOPE_DE_CARACTERES_DEL_PROMPT = 224 * 3;

	private final HttpClient http;
	private final ObjectMapper json = JsonMapper.builder().build();
	private final URI endpoint;
	private final String modelo;
	private final String idioma;
	private final String vocabulario;
	private final String vocabularioFicha;

	public WhisperTranscriptor(String url, String modelo, String idioma, String vocabulario) {
		this(url, modelo, idioma, vocabulario, List.of());
	}

	public WhisperTranscriptor(String url, String modelo, String idioma, String vocabulario,
			List<String> vocabularioFicha) {
		this.endpoint = URI.create(url.replaceAll("/+$", "") + "/v1/audio/transcriptions");
		this.modelo = modelo;
		this.idioma = idioma;
		this.vocabulario = vocabulario;
		this.vocabularioFicha = vocabularioFicha == null ? "" : String.join(", ", vocabularioFicha) + ".";
		this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	}

	@Override
	public String transcribir(byte[] audio, String tipoContenido, Duration plazo, ContextoDeDictado contexto) {
		HttpResponse<String> respuesta;
		try {
			respuesta = http.send(armar(audio, tipoContenido, plazo, contexto), HttpResponse.BodyHandlers.ofString());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new DictadoNoDisponibleException(e);
		}
		catch (IOException | RuntimeException e) {
			log.warn("Whisper no disponible: {}", e.getClass().getSimpleName());
			throw new DictadoNoDisponibleException(e);
		}
		if (respuesta.statusCode() == 415) {
			// speaches responde 415 cuando no puede decodificar el audio: la grabacion esta rota o
			// cortada, no es que el servicio falte. Reintentar no sirve; volver a grabar si.
			throw new DictadoInvalidoException("No se pudo leer la grabacion. Volve a grabar.");
		}
		if (respuesta.statusCode() != 200) {
			log.warn("Whisper respondio con status={}", respuesta.statusCode());
			throw new DictadoNoDisponibleException();
		}
		try {
			return json.readTree(respuesta.body()).path("text").asString("").strip();
		}
		catch (JacksonException e) {
			log.warn("Respuesta de Whisper ilegible");
			throw new DictadoNoDisponibleException(e);
		}
	}

	/**
	 * El prompt de la llamada: el vocabulario base y, con {@code FICHA}, el de la ficha a continuacion.
	 * Si no entran en el tope, se recorta primero el base (por el principio, sin cortar palabras); el de la
	 * ficha solo se toca si por si solo se pasa, y ahi se corta el final.
	 */
	String promptPara(ContextoDeDictado contexto) {
		String base = vocabulario == null ? "" : vocabulario.strip();
		if (contexto != ContextoDeDictado.FICHA || vocabularioFicha.length() <= 1) {
			return base;
		}
		if (vocabularioFicha.length() >= TOPE_DE_CARACTERES_DEL_PROMPT) {
			return cortarElFinal(vocabularioFicha, TOPE_DE_CARACTERES_DEL_PROMPT);
		}
		int lugarParaElBase = TOPE_DE_CARACTERES_DEL_PROMPT - vocabularioFicha.length() - 1;
		if (base.length() > lugarParaElBase) {
			base = cortarElPrincipio(base, lugarParaElBase);
		}
		return base.isEmpty() ? vocabularioFicha : base + " " + vocabularioFicha;
	}

	private static String cortarElPrincipio(String texto, int maximo) {
		if (maximo <= 0) {
			return "";
		}
		String resto = texto.substring(texto.length() - maximo);
		// Si el corte cayo en medio de una palabra, se descarta esa palabra a medias.
		if (!Character.isWhitespace(texto.charAt(texto.length() - maximo - 1))) {
			int espacio = resto.indexOf(' ');
			resto = espacio < 0 ? "" : resto.substring(espacio + 1);
		}
		return resto.strip();
	}

	private static String cortarElFinal(String texto, int maximo) {
		String corte = texto.substring(0, maximo);
		if (!Character.isWhitespace(texto.charAt(maximo))) {
			int espacio = corte.lastIndexOf(' ');
			corte = espacio < 0 ? corte : corte.substring(0, espacio);
		}
		return corte.strip();
	}

	HttpRequest armar(byte[] audio, String tipoContenido, Duration plazo, ContextoDeDictado contexto) {
		String limite = "akine-" + UUID.randomUUID();
		// Sin capacidad inicial calculada del audio: el tope lo pone el servicio (akine.dictado.max-bytes).
		ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
		String tipo = TIPO_MIME.matcher(tipoContenido == null ? "" : tipoContenido).matches()
				? tipoContenido : "application/octet-stream";
		campo(cuerpo, limite, "model", modelo);
		campo(cuerpo, limite, "language", idioma);
		campo(cuerpo, limite, "response_format", "json");
		campo(cuerpo, limite, "temperature", "0");
		String prompt = promptPara(contexto);
		if (!prompt.isBlank()) {
			campo(cuerpo, limite, "prompt", prompt);
		}
		escribir(cuerpo, "--" + limite + "\r\n"
				+ "Content-Disposition: form-data; name=\"file\"; filename=\"dictado." + extension(tipo)
				+ "\"\r\nContent-Type: " + tipo + "\r\n\r\n");
		cuerpo.writeBytes(audio);
		escribir(cuerpo, "\r\n--" + limite + "--\r\n");
		return HttpRequest.newBuilder(endpoint)
				.timeout(plazo)
				.header("Content-Type", "multipart/form-data; boundary=" + limite)
				.POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo.toByteArray()))
				.build();
	}

	/** ffmpeg detecta el formato por los bytes, pero algunos servidores miran la extension. */
	static String extension(String tipoContenido) {
		int barra = tipoContenido.indexOf('/');
		String sub = barra < 0 ? "" : tipoContenido.substring(barra + 1);
		return switch (sub) {
			case "mp4", "m4a", "x-m4a", "aac" -> "m4a";
			case "mpeg", "mp3" -> "mp3";
			case "ogg" -> "ogg";
			case "wav", "x-wav", "wave" -> "wav";
			default -> "webm";
		};
	}

	private static void campo(ByteArrayOutputStream cuerpo, String limite, String nombre, String valor) {
		escribir(cuerpo, "--" + limite + "\r\nContent-Disposition: form-data; name=\"" + nombre + "\"\r\n\r\n"
				+ valor + "\r\n");
	}

	private static void escribir(ByteArrayOutputStream cuerpo, String texto) {
		cuerpo.writeBytes(texto.getBytes(StandardCharsets.UTF_8));
	}
}
