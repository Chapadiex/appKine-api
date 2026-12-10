package com.akine.assistant.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del dictado por voz ({@code akine.dictado.*}). Apagado por defecto: toda llamada
 * responde 409 {@code dictado-deshabilitado}.
 *
 * <p>La propuesta de evaluacion usa el modelo del asistente: necesita ademas
 * {@code akine.asistente.enabled}; sin el, responde 503.
 *
 * @param maxBytes tope del audio; tiene que quedar por debajo de
 *                 {@code spring.servlet.multipart.max-file-size}, o el rechazo es un 500 generico
 */
@ConfigurationProperties(prefix = "akine.dictado")
public record DictadoProperties(
		@DefaultValue("false") boolean enabled,
		@DefaultValue("10485760") long maxBytes,
		@DefaultValue Transcriptor transcriptor) {

	/**
	 * {@code tipo}: {@code whisper} o {@code prueba}. {@code timeoutSegundos}: la primera llamada
	 * con el modelo descargado suma la carga en frio; el default cubre un minuto de audio en CPU.
	 * {@code vocabularioFicha}: palabras que se le suman a Whisper como contexto cuando se dicta la ficha
	 * de ingreso ({@code contexto=FICHA}): condiciones del catalogo, medicamentos comunes y antecedentes.
	 */
	public record Transcriptor(
			@DefaultValue("whisper") String tipo,
			@DefaultValue("http://localhost:8000") String url,
			@DefaultValue("deepdml/faster-whisper-large-v3-turbo-ct2") String modelo,
			@DefaultValue("es") String idioma,
			@DefaultValue("180") int timeoutSegundos,
			@DefaultValue("2") int concurrencia,
			@DefaultValue("Sesión de kinesiología. Dolor EVA, lumbalgia, cervicalgia, dorsalgia, "
					+ "isquiotibiales, cuádriceps, manguito rotador, esguince, tendinopatía, "
					+ "movilidad articular, fortalecimiento, elongación, crioterapia, "
					+ "electroestimulación, TENS, ultrasonido, magnetoterapia.") String vocabulario,
			@DefaultValue({"diabetes", "hipertensión", "cardiopatía", "marcapasos", "osteoporosis", "anticoagulado",
					"embarazo", "cáncer", "epilepsia", "asma", "EPOC", "artrosis", "artritis", "hernia de disco",
					"escoliosis", "fibromialgia", "prótesis", "celiaquía",
					"enalapril", "losartán", "metformina", "levotiroxina", "ibuprofeno", "paracetamol", "omeprazol",
					"atorvastatina", "sintrom", "insulina",
					"alérgico", "penicilina", "operado", "fractura", "esguince", "tabaquismo", "sedentario"})
			java.util.List<String> vocabularioFicha) {
	}
}
