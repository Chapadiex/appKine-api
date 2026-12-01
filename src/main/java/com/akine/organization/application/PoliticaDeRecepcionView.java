package com.akine.organization.application;

import com.akine.organization.spi.ModoCobroPrevio;

/** Como recibe el centro a sus pacientes. {@code version} 0 si nunca se edito. */
public record PoliticaDeRecepcionView(long organizationId, long version, ModoCobroPrevio cobroPrevio) {
}
