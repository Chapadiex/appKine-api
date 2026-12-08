package com.akine.billing.application;

/** Un cobro nuevo quedo confirmado. Lo escucha la facturacion automatica, despues del commit. */
public record CobroRegistrado(long organizationId, long consultorioId, long cobroId, long cuentaId) {
}
