package com.akine.organization.spi;

/**
 * Da de baja la membership {@code PACIENTE} de una cuenta, a pedido del modulo {@code portal}.
 *
 * <p>Sin chequeo de permisos: quien llama ya autorizo (o es el sistema, al dar de baja el perfil
 * de paciente). Solo sirve para memberships de rol {@code PACIENTE}: cualquier otra lanza
 * {@link IllegalStateException}, para que este atajo nunca desvincule a un colaborador.
 * Idempotente: una membership ya revocada no hace nada.
 */
public interface RevocacionDeAccesoDePaciente {

	void revocar(long organizationId, long membershipId, long actorAccountId, String motivo);
}
