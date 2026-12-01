package com.akine.portal.application;

import org.slf4j.MDC;

/** Eventos de auditoria del modulo {@code portal}. */
public final class AuditEvents {

	public static final String ENTITY_ORGANIZATION = "ORGANIZATION";
	public static final String ENTITY_PERSONA = "PERSONA";

	public static final String PORTAL_CONFIGURACION_ACTUALIZADA = "PORTAL_CONFIGURACION_ACTUALIZADA";
	public static final String PORTAL_ACCESO_INVITADO = "PORTAL_ACCESO_INVITADO";
	public static final String PORTAL_ACCESO_REENVIADO = "PORTAL_ACCESO_REENVIADO";
	public static final String PORTAL_ACCESO_ACTIVADO = "PORTAL_ACCESO_ACTIVADO";
	public static final String PORTAL_ACCESO_REVOCADO = "PORTAL_ACCESO_REVOCADO";
	public static final String PORTAL_DOCUMENTO_NO_COINCIDE = "PORTAL_DOCUMENTO_NO_COINCIDE";
	public static final String PORTAL_INVITACION_EN_BLOQUE = "PORTAL_INVITACION_EN_BLOQUE";
	public static final String PORTAL_TRATAMIENTO_CONSULTADO = "PORTAL_TRATAMIENTO_CONSULTADO";

	private AuditEvents() {
	}

	public static String correlationId() {
		return MDC.get("traceId");
	}
}
