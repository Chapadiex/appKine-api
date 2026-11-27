package com.akine.organization.domain;

/**
 * Estado de un intento de pago con Mercado Pago (spec §5). {@code VENCIDO} no se guarda: es un
 * {@code CREADO} cuya preferencia vencio, y se calcula al leer ({@link IntentoDePago#estadoEfectivo}).
 */
public enum EstadoDeIntento {
	CREADO,
	PENDIENTE,
	APROBADO,
	RECHAZADO,
	VENCIDO,
	A_REVISAR,
	DEVUELTO
}
