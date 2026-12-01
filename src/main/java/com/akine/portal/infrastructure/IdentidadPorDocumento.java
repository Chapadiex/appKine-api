package com.akine.portal.infrastructure;

import com.akine.identity.spi.AceptacionDeInvitacionDePaciente;
import com.akine.identity.spi.IdentidadDelPacienteNoVerificadaException;
import com.akine.identity.spi.VerificacionDeIdentidadDelPaciente;
import com.akine.portal.application.VerificacionDelPaciente;
import org.springframework.stereotype.Component;

/** Lo que {@code identity} le pregunta y le avisa al portal durante la aceptacion. */
@Component
class IdentidadPorDocumento implements VerificacionDeIdentidadDelPaciente, AceptacionDeInvitacionDePaciente {

	private final VerificacionDelPaciente verificacion;

	IdentidadPorDocumento(VerificacionDelPaciente verificacion) {
		this.verificacion = verificacion;
	}

	@Override
	public void verificar(long organizationId, long invitacionId, String numeroDocumento) {
		if (!verificacion.verificarYContar(organizationId, invitacionId, numeroDocumento)) {
			throw new IdentidadDelPacienteNoVerificadaException();
		}
	}

	@Override
	public boolean coincide(long organizationId, long invitacionId, String numeroDocumento) {
		return verificacion.coincide(organizationId, invitacionId, numeroDocumento);
	}

	@Override
	public void aceptada(long organizationId, long invitacionId, long accountId, long membershipId) {
		verificacion.activar(organizationId, invitacionId, accountId, membershipId);
	}
}
