package com.akine.organization.application;

import com.akine.organization.spi.Adicional;

import java.util.Set;

/** Publicado dentro de la transaccion que cambia los adicionales de un centro; se atiende despues del commit. */
record AdicionalesCambiados(long organizationId, Set<Adicional> antes, Set<Adicional> despues) {
}
