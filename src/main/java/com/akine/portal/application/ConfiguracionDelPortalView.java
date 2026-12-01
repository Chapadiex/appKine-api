package com.akine.portal.application;

import java.util.Set;

public record ConfiguracionDelPortalView(
		long organizationId,
		long version,
		boolean habilitado,
		boolean invitarAlActivar,
		int anticipacionMinimaHoras,
		int cancelacionHastaHoras,
		int maxTurnosFuturos,
		int diasHaciaAdelante,
		Set<Long> ofertasReservables) {
}
