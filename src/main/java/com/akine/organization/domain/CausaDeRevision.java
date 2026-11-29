package com.akine.organization.domain;

/**
 * Por que una compra directa quedo a revisar o se cerro sola (28/11/2026, tramo B §9.3 y §9.11).
 * Decide si la plataforma puede reintentar el alta: solo {@link #ALTA_FALLIDA}.
 *
 * <ul>
 *   <li>{@link #MONTO_DISTINTO}: Mercado Pago informo otro monto u otra moneda que los cotizados.
 *       Crear el centro registraria el total cotizado y no el cobrado: no se reintenta.</li>
 *   <li>{@link #ALTA_FALLIDA}: el pago esta bien y el alta del centro no termino. Se reintenta.</li>
 *   <li>{@link #DEVUELTO}: Mercado Pago devolvio el pago antes de crear el centro; la compra se
 *       cierra sola.</li>
 *   <li>{@link #SEGUNDO_PAGO}: llego un pago aprobado para una compra que ya no esperaba pago (la
 *       plataforma la habia cerrado, o ya tenia el suyo). No se crea nada: se devuelve en Mercado Pago.</li>
 * </ul>
 */
public enum CausaDeRevision {
	MONTO_DISTINTO,
	ALTA_FALLIDA,
	DEVUELTO,
	SEGUNDO_PAGO
}
