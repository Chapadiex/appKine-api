package com.akine.assistant.domain.exception;

/**
 * El centro no tiene con que responder el asistente (503 {@code asistente-sin-servicio}): no tiene IA
 * contratada, falta la clave que le corresponde, la clave no se puede usar o Claude no respondio con ella. No
 * hay otro modelo al que caer (docs/diseno/AKINE-ia-con-key-propia.md).
 *
 * <p>{@link #getMessage()} es lo que ve el usuario y es el mismo para todos los motivos: no le dice a un
 * usuario del centro si falta la clave o si se quedo sin credito. El {@link #getMotivo() motivo} es para el
 * log y la auditoria.
 */
public class AsistenteSinServicioException extends ModeloNoDisponibleException {

	public static final String MENSAJE_AL_USUARIO =
			"El asistente no está disponible en este momento. Avisale a quien administra el centro.";

	/** Por que no hay servicio. */
	public enum Motivo {
		/** La consulta no tiene organizacion. */
		SIN_ORGANIZACION,
		/** El centro no contrato IA. */
		SIN_IA,
		/** Tiene IA pero no hay clave del origen que le corresponde. */
		SIN_CREDENCIAL,
		/** Hay clave pero no se puede descifrar (cambio la clave del despliegue). */
		CREDENCIAL_INUTILIZABLE,
		/** Con la clave del centro, Claude no respondio: clave revocada, sin credito, cupo o caida. */
		CLAUDE_NO_RESPONDE
	}

	private final Motivo motivo;

	public AsistenteSinServicioException(Motivo motivo) {
		this(motivo, null);
	}

	public AsistenteSinServicioException(Motivo motivo, Throwable causa) {
		super(MENSAJE_AL_USUARIO, causa);
		this.motivo = motivo;
	}

	public Motivo getMotivo() {
		return motivo;
	}
}
