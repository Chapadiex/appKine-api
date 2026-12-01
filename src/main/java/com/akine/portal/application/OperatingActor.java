package com.akine.portal.application;

/**
 * Quien opera, tal como lo dejo el filtro de contexto. Privado del modulo {@code portal}.
 *
 * @param roleCode rol de la membership que gobierna el contexto ({@code PACIENTE} en el portal)
 */
public record OperatingActor(
		long accountId,
		boolean platformAdmin,
		Long contextOrganizationId,
		Long consultorioId,
		String roleCode) {
}
