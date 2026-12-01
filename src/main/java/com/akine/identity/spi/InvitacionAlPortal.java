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

	/**
	 * @return el id de la invitacion emitida
	 * @throws RuntimeException {@code ColaboradorYaVinculadoException} si el correo ya es miembro,
	 *         {@code InvitacionPendienteDuplicadaException} si ya hay una pendiente
	 */
	long emitir(long organizationId, String email, long actorAccountId);

	/** Rota el token y vuelve a mandar el correo. */
	void reenviar(long organizationId, long invitacionId, long actorAccountId);

	/** Cancela la invitacion pendiente; si ya se resolvio, no hace nada. */
	void cancelar(long organizationId, long invitacionId, long actorAccountId, String motivo);
}
