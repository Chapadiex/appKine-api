package com.akine.platform.spi.tenant;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Lectura del {@link HostDelPedido} que {@code platform} dejo en el request.
 *
 * <p>Para la capa {@code api} de cualquier modulo: el controller lo lee y se lo pasa al servicio
 * como parametro. Estatico y sin bean a proposito, para no obligar a cada slice de test de un
 * controller a declarar un mock mas.
 */
public final class HostDelPedidoHttp {

	/** Nombre del atributo del request. */
	public static final String ATRIBUTO = HostDelPedido.class.getName();

	private HostDelPedidoHttp() {
		// Utilidad.
	}

	/**
	 * El host del request. Sin atributo —un slice de test, o el despacho de un error— devuelve
	 * {@link HostDelPedido#sinSubdominios()}: el filtro que lo publica es obligatorio en la cadena
	 * cuando los subdominios estan prendidos ({@code SecurityConfig} no arranca sin el).
	 */
	public static HostDelPedido de(HttpServletRequest request) {
		Object valor = request == null ? null : request.getAttribute(ATRIBUTO);
		return valor instanceof HostDelPedido host ? host : HostDelPedido.sinSubdominios();
	}

	/** Lo publica el filtro de {@code platform}. */
	public static void publicar(HttpServletRequest request, HostDelPedido host) {
		request.setAttribute(ATRIBUTO, host);
	}
}
