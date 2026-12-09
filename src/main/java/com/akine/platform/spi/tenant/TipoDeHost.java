package com.akine.platform.spi.tenant;

/**
 * Que es el host por el que llego el request, con los subdominios por tenant prendidos
 * (docs/diseno/multitenant-subdominios.md §3.4).
 */
public enum TipoDeHost {

	/** El dominio base: landing, pedido de alta y consola de la plataforma. */
	RAIZ,

	/** {@code {slug}.BASE_DOMAIN} de un tenant que existe y esta vigente. */
	TENANT,

	/**
	 * Cualquier otro: un host fuera del dominio base, dos niveles de subdominio o un subdominio
	 * reservado. Solo llega a {@code /actuator}: el resto lo corta el filtro con 404.
	 */
	DESCONOCIDO
}
