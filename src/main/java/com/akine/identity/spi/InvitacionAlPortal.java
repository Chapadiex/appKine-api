package com.akine.identity.spi;

/**
 * Invitaciones de rol {@code PACIENTE}, pedidas por el modulo {@code portal}.
 *
 * <p>No chequea {@code colaborador:manage}: quien llama ya autorizo con {@code paciente:manage}
 * o es el propio sistema (al activar un perfil, o la invitacion en bloque). Mantiene todo lo
 * demas de una invitacion: correo por el outbox, token con vencimiento, una sola pendiente por
 * correo y organizacion, y 409 si el correo ya es miembro del centro.
 */
public interface InvitacionAlPortal {

	/** Por que no se puede invitar a ese correo, sin lanzar. */
	enum Impedimento {
		/** El correo ya tiene una membership vigente en el centro (colaborador u otro paciente). */
		YA_VINCULADO,
		/** Ya hay una invitacion pendiente para ese correo en el centro. */
		INVITACION_PENDIENTE
	}

	/**
	 * Pregunta antes de {@link #emitir}: quien invita dentro de una transaccion ajena (el alta de
	 * un paciente) no puede dejar que {@code emitir} lance, porque la excepcion marca esa
	 * transaccion para revertir aunque se la atrape.
	 */
	java.util.Optional<Impedimento> impedimento(long organizationId, String email);

	/**
	 * @return el id de la invitacion emitida
	 * @throws RuntimeException {@code ColaboradorYaVinculadoException} si el correo ya es miembro,
	 *         {@code InvitacionPendienteDuplicadaException} si ya hay una pendiente
	 */
	long emitir(long organizationId, String email, long actorAccountId);

	/** Rota el token y vuelve a mandar el correo. */
	void reenviar(long organizationId, long invitacionId, long actorAccountId);

	/**
	 * Si la invitacion sigue esperando respuesta. {@code false} si el paciente la rechazo, alguien la
	 * cancelo o ya se acepto: el portal deja de tratarla como pendiente.
	 */
	boolean siguePendiente(long organizationId, long invitacionId);

	/** Cancela la invitacion pendiente; si ya se resolvio, no hace nada. */
	void cancelar(long organizationId, long invitacionId, long actorAccountId, String motivo);
}
