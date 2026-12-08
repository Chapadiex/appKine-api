package com.akine.assistant.domain.exception;

import com.akine.platform.spi.modelo.ModeloSinServicioException;
import com.akine.platform.spi.problem.ProblemType;

/**
 * El transcriptor, o el modelo que reparte el texto en campos, no responde o se vencio el plazo. Si el
 * centro no tiene IA contratada o su credencial no sirve ({@link #sinServicio()}), el mensaje es el generico
 * del servicio de IA.
 */
public class DictadoNoDisponibleException extends RuntimeException {

	private final ProblemType sinServicio;

	public DictadoNoDisponibleException() {
		super("El dictado no esta disponible en este momento.");
		this.sinServicio = null;
	}

	public DictadoNoDisponibleException(Throwable causa) {
		super(causa instanceof ModeloSinServicioException ? causa.getMessage()
				: "El dictado no esta disponible en este momento.", causa);
		this.sinServicio = causa instanceof ModeloSinServicioException sin ? sin.tipo() : null;
	}

	/**
	 * Si el centro no tiene con que atender (sin IA, sin credencial utilizable o sin cupo), su problema; si
	 * no, {@code null}.
	 */
	public ProblemType sinServicio() {
		return sinServicio;
	}
}
