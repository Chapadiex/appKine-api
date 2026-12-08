package com.akine.knowledge.domain.exception;

import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.ModeloSinServicioException;

/**
 * El modelo de lenguaje no responde o se vencio el plazo. Si el centro no tiene IA contratada o su credencial
 * no sirve ({@link #sinServicio()}), el mensaje es el generico del servicio de IA, el mismo para todos los
 * motivos.
 */
public class AsistenteNoDisponibleException extends RuntimeException {

	private final boolean sinServicio;

	public AsistenteNoDisponibleException() {
		super("El asistente no esta disponible en este momento.");
		this.sinServicio = false;
	}

	public AsistenteNoDisponibleException(Throwable causa) {
		super(causa instanceof ModeloSinServicioException ? ModeloSinServicioException.MENSAJE_AL_USUARIO
				: "El asistente no esta disponible en este momento.", causa);
		this.sinServicio = causa instanceof ModeloSinServicioException;
	}

	/** El centro no tiene con que atender: sin IA o sin credencial utilizable. */
	public boolean sinServicio() {
		return sinServicio;
	}
}
