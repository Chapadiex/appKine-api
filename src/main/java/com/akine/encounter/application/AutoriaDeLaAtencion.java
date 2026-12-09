package com.akine.encounter.application;

import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;

/**
 * Quien puede escribir una atencion ajena (decision del usuario del 08/12/2026).
 *
 * <p>La atencion es del profesional del turno y sigue a su nombre. El administrador de la
 * organizacion ({@code ORG_ADMIN}) puede iniciarla y cargarla por el: la Sesion queda del
 * profesional y la auditoria registra la cuenta que la escribio. Cualquier otro colaborador sigue
 * recibiendo 409 {@code sesion-ajena} o "lo atiende otro profesional".
 */
final class AutoriaDeLaAtencion {

	static final String ROL_ADMINISTRADOR = "ORG_ADMIN";

	private AutoriaDeLaAtencion() {
	}

	static boolean esAdministrador(
			ConsultorioMembershipDirectory memberships, long organizationId, long accountId) {
		return memberships.findByAccount(organizationId, accountId).stream()
				.filter(ConsultorioMembershipSnapshot::active)
				.anyMatch(membership -> ROL_ADMINISTRADOR.equals(membership.roleCode()));
	}
}
