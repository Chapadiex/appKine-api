package com.akine.organization.spi;

import java.util.UUID;

/**
 * Puerto invertido: la plataforma reintenta el alta de una compra directa desde la bandeja de
 * pagos (28/11/2026, tramo B §3.3). Lo implementa {@code identity}, que es quien crea el centro e
 * invita al duenio; {@code organization} lo usa sin importar a {@code identity}.
 */
public interface ReintentoDeAltaPorCompra {

	/**
	 * Corre el alta en el acto, por el mismo camino que el alta automatica. Si falla, la compra queda
	 * A_REVISAR con el motivo nuevo y no se lanza nada: el resultado se lee de la compra.
	 */
	void reintentar(UUID referencia);
}
