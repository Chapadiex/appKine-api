package com.akine.organization.domain;

/**
 * Avance de una compra directa desde la landing (28/11/2026, tramo B §3.2 y §9.3).
 *
 * <ul>
 *   <li>{@link #ESPERANDO_PAGO}: el intento todavia no tiene un pago aprobado.</li>
 *   <li>{@link #PROVISIONANDO}: pago aprobado; el alta del centro corre (o hay que relanzarla).</li>
 *   <li>{@link #LISTA}: centro creado, duenio invitado y cobro acreditado. Terminal.</li>
 *   <li>{@link #A_REVISAR}: la plata entro pero el alta no termino; lo decide la plataforma.</li>
 *   <li>{@link #CERRADA}: la plataforma la resolvio sin cobro (devolucion en Mercado Pago). Terminal.</li>
 * </ul>
 */
public enum EstadoDeCompra {
	ESPERANDO_PAGO,
	PROVISIONANDO,
	LISTA,
	A_REVISAR,
	CERRADA
}
