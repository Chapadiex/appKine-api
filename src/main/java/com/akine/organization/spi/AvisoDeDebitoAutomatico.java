package com.akine.organization.spi;

/**
 * Hay que avisar a los administradores del centro algo del debito automatico (01/12/2026,
 * docs/diseno/AKINE-debito-automatico.md §5.3 y §5.4). Se publica dentro de la transaccion;
 * {@code identity} lo encola despues del commit.
 *
 * @param clave unica por hecho (el id del cobro autorizado o del debito): la misma notificacion
 *              repetida de Mercado Pago no encola dos veces
 */
public record AvisoDeDebitoAutomatico(long organizationId, String nombreCentro, Tipo tipo, String clave) {

	public enum Tipo {
		COBRO_RECHAZADO,
		CANCELADO_POR_MERCADO_PAGO
	}
}
