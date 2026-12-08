package com.akine.billing.application;

/** Un cobro quedo anulado. Si tenia factura, la facturacion le emite la nota de credito despues del commit. */
public record CobroAnulado(long organizationId, long consultorioId, long cobroId, long cuentaId) {
}
