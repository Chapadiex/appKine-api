package com.akine.assistant.domain.exception;

/**
 * El centro con IA integrada llego al cupo mensual de IA (503 {@code ia-cupo-agotado}): la consulta no se manda a
 * Claude. Es un {@link ModeloNoDisponibleException}; Telegram la contesta con su mensaje.
 */
public class AsistenteCupoAgotadoException extends ModeloNoDisponibleException {

	public static final String MENSAJE_AL_USUARIO =
			"El asistente llegó al cupo de este mes y no puede responder. Avisale a quien administra el centro.";

	public AsistenteCupoAgotadoException(Throwable causa) {
		super(MENSAJE_AL_USUARIO, causa);
	}
}
