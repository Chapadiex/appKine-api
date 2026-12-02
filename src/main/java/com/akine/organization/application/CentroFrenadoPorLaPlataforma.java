package com.akine.organization.application;

/**
 * La plataforma paso la suscripcion a SUSPENDIDA o CANCELADA guardada (01/12/2026). Se publica
 * dentro de la transaccion y el debito automatico se cancela despues del commit, fuera de ella
 * (docs/diseno/AKINE-debito-automatico.md §5.6).
 */
public record CentroFrenadoPorLaPlataforma(long organizationId) {
}
