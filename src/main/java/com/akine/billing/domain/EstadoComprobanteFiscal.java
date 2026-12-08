package com.akine.billing.domain;

/**
 * {@code PENDIENTE} nace con el pedido y espera a ARCA; {@code AUTORIZADO} tiene numero y CAE;
 * {@code RECHAZADO} se puede reintentar; {@code CANCELADO} es una factura que nunca se autorizo y
 * cuyo cobro se anulo: no hay nada que cancelar con nota de credito.
 */
public enum EstadoComprobanteFiscal {
	PENDIENTE,
	AUTORIZADO,
	RECHAZADO,
	CANCELADO
}
