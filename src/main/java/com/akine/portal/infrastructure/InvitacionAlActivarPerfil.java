package com.akine.portal.infrastructure;

import com.akine.person.spi.PerfilDePacienteObserver;
import com.akine.portal.application.AccesoAlPortalService;
import com.akine.portal.application.ConfiguracionDelPortalService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Al dar de alta un paciente lo invita al portal, si el centro lo pidio; al darlo de baja revoca
 * su acceso. Ninguno de los dos caminos lanza por una regla (ver {@link PerfilDePacienteObserver}).
 */
@Component
class InvitacionAlActivarPerfil implements PerfilDePacienteObserver {

	private static final Logger log = LoggerFactory.getLogger(InvitacionAlActivarPerfil.class);

	private final AccesoAlPortalService accesos;
	private final ConfiguracionDelPortalService configuracion;

	InvitacionAlActivarPerfil(AccesoAlPortalService accesos, ConfiguracionDelPortalService configuracion) {
		this.accesos = accesos;
		this.configuracion = configuracion;
	}

	@Override
	public void activado(long organizationId, long personaId, long actorAccountId) {
		if (!configuracion.politicaDe(organizationId).invitaAlActivar()) {
			return;
		}
		AccesoAlPortalService.Resultado resultado =
				accesos.invitarSiCorresponde(organizationId, personaId, actorAccountId);
		log.info("Invitacion al portal al activar el perfil: personaId={} resultado={}", personaId, resultado);
	}

	@Override
	public void desactivado(long organizationId, long personaId, long actorAccountId, String motivo) {
		accesos.revocarPorBajaDelPerfil(organizationId, personaId, actorAccountId, motivo);
	}
}
