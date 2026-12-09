package com.akine.platform.spi.tenant;

/**
 * La raiz publica del frontend para un enlace absoluto: correo, Telegram, retorno de un pago
 * (docs/diseno/multitenant-subdominios.md §3.7).
 *
 * <p>Con los subdominios prendidos, un enlace que es de un centro tiene que llevar a su subdominio:
 * la sesion es por subdominio y una pantalla abierta en otro no encuentra la del centro. Apagados,
 * o sin centro, la raiz configurada tal cual.
 */
public interface EnlacesPublicos {

	/**
	 * @param baseConfigurada la raiz del entorno ({@code https://akine.app}, {@code http://localhost:4200})
	 * @param organizationId  el centro del enlace, o {@code null} si no es de ninguno
	 * @return {@code https://{slug}.akine.app} con el slug del centro, o {@code baseConfigurada} sin
	 *         cambios; nunca con barra final agregada
	 */
	String base(String baseConfigurada, Long organizationId);
}
