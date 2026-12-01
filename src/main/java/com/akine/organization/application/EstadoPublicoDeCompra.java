package com.akine.organization.application;

/**
 * El estado de una compra directa como lo ve la pagina publica de resultado (28/11/2026, tramo B
 * §4 y §5). Junta el del intento y el de la compra en lo que el comprador necesita saber.
 */
public enum EstadoPublicoDeCompra {
	/** Todavia no hay pago: el comprador no termino en Mercado Pago, o la notificacion no llego. */
	ESPERANDO_PAGO,
	/** Mercado Pago lo tiene pendiente de acreditar (efectivo, revision). */
	PAGO_PENDIENTE,
	/** Rechazado: puede reintentar. */
	RECHAZADO,
	/** Pago aprobado; el centro se esta creando. */
	PROVISIONANDO,
	/** Centro creado: le llego un correo para fijar su contrasena. */
	LISTA,
	/** La plata entro pero algo no termino: AKINE lo revisa y le escribe. */
	A_REVISAR,
	/** Mercado Pago devolvio el pago antes de crear el centro: no se crea nada. */
	DEVUELTA,
	/** La preferencia vencio sin pago, o la referencia no existe. */
	VENCIDA
}
