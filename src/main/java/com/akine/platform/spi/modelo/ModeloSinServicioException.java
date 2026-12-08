package com.akine.platform.spi.modelo;

/**
 * El centro no tiene con que atender la funcion de IA: no contrato IA, falta la clave que le corresponde o
 * no se puede usar. Es un caso de {@link ModeloNoDisponibleException}: cada modulo la traduce a su problema
 * tipado. {@link #getMessage()} es lo que ve el usuario y es el mismo para todos los motivos; el
 * {@link #getMotivo() motivo} es para el log.
 */
public class ModeloSinServicioException extends ModeloNoDisponibleException {

	public static final String MENSAJE_AL_USUARIO =
			"La función de IA no está disponible en este momento. Avisale a quien administra el centro.";

	public enum Motivo { SIN_ORGANIZACION, SIN_IA, SIN_CREDENCIAL, CREDENCIAL_INUTILIZABLE }

	private final Motivo motivo;

	public ModeloSinServicioException(Motivo motivo) {
		super(MENSAJE_AL_USUARIO);
		this.motivo = motivo;
	}

	public Motivo getMotivo() {
		return motivo;
	}
}
