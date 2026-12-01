package com.akine.portal.application;

import java.time.Instant;

/**
 * El acceso al portal de una persona, para el bloque "Portal" de su ficha.
 *
 * @param motivoSinInvitar por que todavia no se la puede invitar; nulo si se puede o si ya tiene
 *                         acceso
 */
public record AccesoAlPortalView(
		Estado estado,
		String email,
		Instant invitadoEn,
		Instant activoDesde,
		Instant revocadoEn,
		String revocadoMotivo,
		MotivoSinInvitar motivoSinInvitar) {

	public enum Estado { SIN_INVITAR, INVITADO, ACTIVO, REVOCADO }

	public enum MotivoSinInvitar {
		PORTAL_APAGADO, SIN_PERFIL, SIN_EMAIL, SIN_DOCUMENTO, YA_ES_COLABORADOR, INVITACION_PENDIENTE
	}
}
