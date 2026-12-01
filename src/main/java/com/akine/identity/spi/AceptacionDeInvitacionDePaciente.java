package com.akine.identity.spi;

/**
 * Aviso de que una invitacion de paciente se acepto. Lo implementa {@code portal} para dejar el
 * acceso ACTIVO. Corre dentro de la transaccion de la aceptacion: si falla, la aceptacion entera
 * se revierte y no queda una membership PACIENTE sin acceso.
 */
public interface AceptacionDeInvitacionDePaciente {

	void aceptada(long organizationId, long invitacionId, long accountId, long membershipId);
}
