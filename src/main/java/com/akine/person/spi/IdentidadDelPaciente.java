package com.akine.person.spi;

/** Lo minimo para confirmar que quien acepta una invitacion es la persona del padron. */
public interface IdentidadDelPaciente {

	/**
	 * Compara contra el documento normalizado de la persona (sin puntos, guiones ni espacios).
	 * Una persona sin documento nunca coincide.
	 */
	boolean documentoCoincide(long organizationId, long personaId, String numeroDocumento);

	boolean tieneDocumento(long organizationId, long personaId);
}
