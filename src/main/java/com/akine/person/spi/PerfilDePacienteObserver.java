package com.akine.person.spi;

/**
 * Aviso de que una persona paso a ser paciente, o dejo de serlo. Lo implementa {@code portal}:
 * al activar invita al portal (si el centro lo pidio) y al desactivar revoca el acceso.
 *
 * <p>Corre dentro de la transaccion del alta o de la baja. <b>Quien lo implementa no puede
 * lanzar por una regla de negocio</b>: una excepcion que cruza un proxy transaccional deja la
 * transaccion marcada para revertir aunque alguien la atrape, y el alta del paciente fallaria
 * por una invitacion que no se pudo mandar. Las reglas se preguntan antes, no se atrapan.
 */
public interface PerfilDePacienteObserver {

	void activado(long organizationId, long personaId, long actorAccountId);

	/** Tambien al dar de baja a la persona, que se lleva su perfil. */
	void desactivado(long organizationId, long personaId, long actorAccountId, String motivo);
}
