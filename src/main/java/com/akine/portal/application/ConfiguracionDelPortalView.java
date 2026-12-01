package com.akine.portal.application;

import java.util.List;
import java.util.Set;

/**
 * @param ofertasElegibles las ofertas activas e individuales del centro, con su sede: lo que la
 *                         pantalla ofrece para marcar como reservable
 */
public record ConfiguracionDelPortalView(
		long organizationId,
		long version,
		boolean habilitado,
		boolean invitarAlActivar,
		int anticipacionMinimaHoras,
		int cancelacionHastaHoras,
		int maxTurnosFuturos,
		int diasHaciaAdelante,
		Set<Long> ofertasReservables,
		List<OfertaElegible> ofertasElegibles) {

	public ConfiguracionDelPortalView(long organizationId, long version, boolean habilitado, boolean invitarAlActivar,
			int anticipacionMinimaHoras, int cancelacionHastaHoras, int maxTurnosFuturos, int diasHaciaAdelante,
			Set<Long> ofertasReservables) {
		this(organizationId, version, habilitado, invitarAlActivar, anticipacionMinimaHoras, cancelacionHastaHoras,
				maxTurnosFuturos, diasHaciaAdelante, ofertasReservables, List.of());
	}

	public ConfiguracionDelPortalView conElegibles(List<OfertaElegible> elegibles) {
		return new ConfiguracionDelPortalView(organizationId, version, habilitado, invitarAlActivar,
				anticipacionMinimaHoras, cancelacionHastaHoras, maxTurnosFuturos, diasHaciaAdelante, ofertasReservables,
				List.copyOf(elegibles));
	}

	public record OfertaElegible(long ofertaId, String nombre, String consultorioNombre) {
	}
}
