package com.akine.portal.domain.port;

import com.akine.portal.domain.PortalAcceso;
import com.akine.portal.domain.PortalPolitica;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/** Puertos de persistencia del modulo {@code portal}. */
public final class PortalRepositoryPorts {

	private PortalRepositoryPorts() {
	}

	public interface AccesoPort {

		/** El acceso no revocado de la persona, si hay. */
		Optional<PortalAcceso> vivoDeLaPersona(long organizationId, long personaId);

		/** El ultimo acceso de la persona, en cualquier estado. */
		Optional<PortalAcceso> ultimoDeLaPersona(long organizationId, long personaId);

		Optional<PortalAcceso> activoDeLaCuenta(long organizationId, long accountId);

		Optional<PortalAcceso> porInvitacion(long organizationId, long invitacionId);

		PortalAcceso saveAndFlush(PortalAcceso acceso);
	}

	public interface InvitacionEnBloquePort {

		Optional<com.akine.portal.domain.PortalInvitacionEnBloque> ultimoDe(long organizationId);

		Optional<com.akine.portal.domain.PortalInvitacionEnBloque> porId(long id);

		/** Un pedido EN_CURSO cualquiera, bloqueado; otro worker lo saltea. */
		Optional<com.akine.portal.domain.PortalInvitacionEnBloque> tomarUnoEnCurso();

		com.akine.portal.domain.PortalInvitacionEnBloque saveAndFlush(
				com.akine.portal.domain.PortalInvitacionEnBloque pedido);
	}

	public interface PoliticaPort {

		Optional<PortalPolitica> de(long organizationId);

		PortalPolitica saveAndFlush(PortalPolitica politica);

		Set<Long> ofertasReservables(long organizationId);

		/** Reemplaza la lista entera de ofertas reservables del centro. */
		void reemplazarOfertas(long organizationId, Collection<Long> ofertaIds);
	}
}
