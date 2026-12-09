package com.akine.assistant.infrastructure.config;

import com.akine.assistant.application.RepartidorDeEvaluacion;
import com.akine.assistant.application.RepartidorDeFicha;
import com.akine.assistant.domain.DictadoAjustes;
import com.akine.platform.spi.modelo.ModelosPorCentro;
import com.akine.assistant.domain.port.Transcriptor;
import com.akine.assistant.infrastructure.TranscriptorConCupo;
import com.akine.assistant.infrastructure.TranscriptorDePrueba;
import com.akine.assistant.infrastructure.WhisperTranscriptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Set;

/**
 * Cableado del dictado por voz (docs/diseno/AKINE-dictado-por-voz.md).
 *
 * <p>El transcriptor existe siempre, aunque el dictado este apagado: crearlo no abre conexiones, y
 * el servicio corta con 409 antes de usarlo. Asi no hace falta pedirlo por {@code ObjectProvider}.
 */
@Configuration
@EnableConfigurationProperties(DictadoProperties.class)
public class DictadoConfig {

	static final String PROMPT_EVALUACION = "asistente/prompt-evaluacion-dictada.txt";
	static final String PROMPT_FICHA = "asistente/prompt-ficha-dictada.txt";
	static final Set<String> TIPOS_DE_TRANSCRIPTOR = Set.of("whisper", "prueba");

	@Bean
	public DictadoAjustes dictadoAjustes(DictadoProperties properties) {
		String tipo = properties.transcriptor().tipo();
		if (properties.enabled() && !TIPOS_DE_TRANSCRIPTOR.contains(tipo)) {
			throw new IllegalStateException("akine.dictado.transcriptor.tipo='" + tipo
					+ "' no es valido: tiene que ser whisper o prueba");
		}
		return new DictadoAjustes(properties.enabled(),
				Duration.ofSeconds(properties.transcriptor().timeoutSegundos()), properties.maxBytes());
	}

	@Bean
	public Transcriptor transcriptorDelDictado(DictadoProperties properties) {
		DictadoProperties.Transcriptor t = properties.transcriptor();
		if ("prueba".equals(t.tipo())) {
			return new TranscriptorDePrueba();
		}
		return new TranscriptorConCupo(new WhisperTranscriptor(t.url(), t.modelo(), t.idioma(), t.vocabulario(), t.vocabularioFicha()),
				t.concurrencia());
	}

	/** Reparte con el modelo del centro (su plan); sin IA o sin credencial, la propuesta responde 503. */
	@Bean
	public RepartidorDeEvaluacion repartidorDeEvaluacionDictada(ModelosPorCentro modelos,
			DictadoProperties properties) {
		return new RepartidorDeEvaluacion(modelos, AsistenteConfig.leerPrompt(PROMPT_EVALUACION),
				Duration.ofSeconds(properties.transcriptor().timeoutSegundos()));
	}

	/** Reparte la ficha de ingreso con el modelo del centro; mismo plazo que la evaluacion hasta medirlo (F2). */
	@Bean
	public RepartidorDeFicha repartidorDeFichaDictada(ModelosPorCentro modelos, DictadoProperties properties) {
		return new RepartidorDeFicha(modelos, AsistenteConfig.leerPrompt(PROMPT_FICHA),
				Duration.ofSeconds(properties.transcriptor().timeoutSegundos()));
	}
}
