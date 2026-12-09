package com.akine.platform.spi.modelo;

import com.akine.platform.spi.problem.ProblemType;

/**
 * El centro no tiene con que atender la funcion de IA: no contrato IA, falta la clave que le corresponde, no
 * se puede usar o llego al cupo del mes. Es un caso de {@link ModeloNoDisponibleException}: cada modulo la traduce a su problema
 * tipado. {@link #getMessage()} es lo que ve el usuario y es el mismo para todos los motivos salvo el
 * cupo agotado; el {@link #getMotivo() motivo} es para el log.
 */
public class ModeloSinServicioException extends ModeloNoDisponibleException {

	public static final String MENSAJE_AL_USUARIO =
			"La función de IA no está disponible en este momento. Avisale a quien administra el centro.";

	public static final String MENSAJE_CUPO_AGOTADO =
			"La IA del centro llegó al cupo de este mes y no puede responder. Avisale a quien administra el centro.";

	public enum Motivo { SIN_ORGANIZACION, SIN_IA, SIN_CREDENCIAL, CREDENCIAL_INUTILIZABLE, CUPO_AGOTADO }

	private final Motivo motivo;

	public ModeloSinServicioException(Motivo motivo) {
		super(motivo == Motivo.CUPO_AGOTADO ? MENSAJE_CUPO_AGOTADO : MENSAJE_AL_USUARIO);
		this.motivo = motivo;
	}

	/** El problema con el que cada modulo la responde (503). */
	public ProblemType tipo() {
		return motivo == Motivo.CUPO_AGOTADO ? ProblemType.IA_CUPO_AGOTADO : ProblemType.ASISTENTE_SIN_SERVICIO;
	}

	public Motivo getMotivo() {
		return motivo;
	}
}
