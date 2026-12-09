package com.akine.assistant.infrastructure;

import com.akine.assistant.domain.ContextoDeDictado;
import com.akine.assistant.infrastructure.config.DictadoProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** El cuerpo multipart que recibe Whisper, visto desde un servidor local: nunca sale a la red. */
class WhisperTranscriptorTest {

	private static final String BASE = "Sesión de kinesiología. Dolor EVA, lumbalgia, cervicalgia.";
	private static final List<String> FICHA = List.of("diabetes", "hernia de disco", "enalapril", "penicilina");
	private static final Pattern PROMPT = Pattern.compile(
			"name=\"prompt\"\r\n\r\n(.*?)\r\n--akine-", Pattern.DOTALL);

	private HttpServer servidor;
	private final AtomicReference<String> cuerpo = new AtomicReference<>();

	@BeforeEach
	void levantar() throws Exception {
		servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/v1/audio/transcriptions", ex -> {
			cuerpo.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
			byte[] ok = "{\"text\":\" hola \"}".getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(200, ok.length);
			ex.getResponseBody().write(ok);
			ex.close();
		});
		servidor.start();
	}

	@AfterEach
	void bajar() {
		servidor.stop(0);
	}

	private WhisperTranscriptor transcriptor(String base, List<String> ficha) {
		return new WhisperTranscriptor("http://127.0.0.1:" + servidor.getAddress().getPort(), "modelo", "es", base,
				ficha);
	}

	/** El prompt, como lo lee Whisper: los bytes UTF-8 que viajaron, no los de ISO-8859-1 con que se capturaron. */
	private String promptEnviado() {
		Matcher m = PROMPT.matcher(cuerpo.get());
		return m.find() ? new String(m.group(1).getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8) : null;
	}

	@Test
	void sin_contexto_o_con_otro_valor_manda_solo_el_vocabulario_base() {
		WhisperTranscriptor t = transcriptor(BASE, FICHA);

		assertThat(t.transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5))).isEqualTo("hola");
		assertThat(promptEnviado()).isEqualTo(BASE);

		t.transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5),
				ContextoDeDictado.deTexto("OTRA_COSA"));
		assertThat(promptEnviado()).isEqualTo(BASE);
	}

	@Test
	void con_contexto_ficha_manda_el_base_y_a_continuacion_el_de_la_ficha() {
		transcriptor(BASE, FICHA).transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5),
				ContextoDeDictado.deTexto("FICHA"));

		assertThat(promptEnviado()).isEqualTo(BASE + " diabetes, hernia de disco, enalapril, penicilina.");
	}

	@Test
	void con_los_vocabularios_por_defecto_entran_los_dos_enteros_dentro_del_tope() {
		DictadoProperties.Transcriptor porDefecto = new org.springframework.boot.context.properties.bind.Binder(
				new org.springframework.boot.context.properties.source.MapConfigurationPropertySource())
				.bindOrCreate("akine.dictado", DictadoProperties.class).transcriptor();

		transcriptor(porDefecto.vocabulario(), porDefecto.vocabularioFicha()).transcribir(new byte[] {1},
				"audio/webm", Duration.ofSeconds(5), ContextoDeDictado.FICHA);

		String prompt = promptEnviado();
		assertThat(prompt).startsWith(porDefecto.vocabulario()).contains("diabetes", "sedentario");
		assertThat(prompt.length()).isLessThanOrEqualTo(WhisperTranscriptor.TOPE_DE_CARACTERES_DEL_PROMPT);
	}

	@Test
	void el_vocabulario_de_la_ficha_por_defecto_trae_las_palabras_del_catalogo() {
		List<String> ficha = vocabularioFichaPorDefecto();

		assertThat(ficha).contains("diabetes", "hernia de disco", "EPOC", "enalapril", "sintrom", "penicilina",
				"sedentario").hasSize(35);
	}

	@Test
	void respeta_el_tope_recortando_primero_el_base_y_nunca_el_de_la_ficha() {
		String baseLargo = ("palabra" + " ").repeat(200).strip();
		WhisperTranscriptor t = transcriptor(baseLargo, FICHA);

		t.transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5), ContextoDeDictado.FICHA);

		String prompt = promptEnviado();
		String ficha = "diabetes, hernia de disco, enalapril, penicilina.";
		assertThat(prompt.length()).isLessThanOrEqualTo(WhisperTranscriptor.TOPE_DE_CARACTERES_DEL_PROMPT);
		assertThat(prompt).endsWith(ficha);
		// El base se recorta por el principio, sin dejar palabras partidas.
		assertThat(prompt.substring(0, prompt.length() - ficha.length()).strip().split(" "))
				.allMatch("palabra"::equals);
	}

	@Test
	void si_la_ficha_sola_se_pasa_del_tope_se_corta_su_final_y_no_va_el_base() {
		List<String> enorme = java.util.stream.IntStream.range(0, 200).mapToObj(i -> "termino" + i).toList();
		WhisperTranscriptor t = transcriptor(BASE, enorme);

		String prompt = t.promptPara(ContextoDeDictado.FICHA);

		assertThat(prompt.length()).isLessThanOrEqualTo(WhisperTranscriptor.TOPE_DE_CARACTERES_DEL_PROMPT);
		assertThat(prompt).startsWith("termino0, termino1,").doesNotContain("kinesiología");
		assertThat(prompt).doesNotEndWith("termino").matches(".*termino\\d+,?");
	}

	@Test
	void sin_vocabulario_base_con_ficha_manda_solo_el_de_la_ficha_y_sin_nada_no_manda_prompt() {
		transcriptor("", FICHA).transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5),
				ContextoDeDictado.FICHA);
		assertThat(promptEnviado()).isEqualTo("diabetes, hernia de disco, enalapril, penicilina.");

		transcriptor("", FICHA).transcribir(new byte[] {1}, "audio/webm", Duration.ofSeconds(5));
		assertThat(cuerpo.get()).doesNotContain("name=\"prompt\"");
	}

	/** Por el enlazador de Spring, para ver los {@code @DefaultValue} reales. */
	private static List<String> vocabularioFichaPorDefecto() {
		return new org.springframework.boot.context.properties.bind.Binder(
				new org.springframework.boot.context.properties.source.MapConfigurationPropertySource())
				.bindOrCreate("akine.dictado", DictadoProperties.class).transcriptor().vocabularioFicha();
	}
}
