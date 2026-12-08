package com.akine.assistant.domain.exception;

import com.akine.platform.spi.modelo.ModeloSinServicioException;

/**
 * El transcriptor, o el modelo que reparte el texto en campos, no responde o se vencio el plazo. Si el
 * centro no tiene IA contratada o su credencial no sirve ({@link #sinServicio()}), el mensaje es el generico
 * del servicio de IA.
 */
public class DictadoNoDisponibleException extends RuntimeException {

	private final boolean sinServicio;

	public DictadoNoDisponibleException() {
		super("El dictado no esta disponible en este momento.");
		this.sinServicio = false;
	}

	public DictadoNoDisponibleException(Throwable causa) {
		super(causa instanceof ModeloSinServicioException ? ModeloSinServicioException.MENSAJE_AL_USUARIO
				: "El dictado no esta disponible en este momento.", causa);
		this.sinServicio = causa instanceof ModeloSinServicioException;
	}

	/** El centro no tiene con que atender: sin IA o sin credencial utilizable. */
	public boolean sinServicio() {
		return sinServicio;
	}
}
