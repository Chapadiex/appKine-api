package com.akine.organization.domain;

/**
 * Estado del debito automatico de la suscripcion (01/12/2026, V68, docs/diseno/AKINE-debito-automatico.md §4.1).
 *
 * <ul>
 *   <li>{@link #PENDIENTE}: creado en Mercado Pago, el centro todavia no lo autorizo;</li>
 *   <li>{@link #AUTORIZADO}: Mercado Pago cobra cada mes;</li>
 *   <li>{@link #PAUSADO}: Mercado Pago dejo de cobrar por ahora;</li>
 *   <li>{@link #CANCELADO}: termino (centro, plataforma, Mercado Pago o vencido sin autorizar).</li>
 * </ul>
 */
public enum EstadoDeDebito {
	PENDIENTE,
	AUTORIZADO,
	PAUSADO,
	CANCELADO;

	/** Ocupa el lugar del unico debito vivo del centro. */
	public boolean vivo() {
		return this != CANCELADO;
	}
}
