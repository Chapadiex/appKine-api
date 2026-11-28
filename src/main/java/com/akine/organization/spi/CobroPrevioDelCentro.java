package com.akine.organization.spi;

/**
 * Lo que el centro decidio sobre cobrar antes de atender. Vale para todas sus sedes y servicios.
 * Un centro que nunca lo configuro responde {@link ModoCobroPrevio#APAGADO}.
 */
public interface CobroPrevioDelCentro {

	ModoCobroPrevio modo(long organizationId);
}
