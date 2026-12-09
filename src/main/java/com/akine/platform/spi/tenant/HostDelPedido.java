package com.akine.platform.spi.tenant;

/**
 * El host por el que llego el request, ya resuelto contra la base
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p>Lo publica {@code platform} como atributo del request antes de cualquier otra pieza de la
 * cadena. El slug sale <b>solo</b> del {@code Host} (o de {@code X-Forwarded-Host} detras de un
 * proxy de confianza), nunca de algo que el cliente controle por otro canal.
 *
 * <p>Record puro, sin servlet, para que la capa {@code application} lo reciba como parametro: la
 * lectura desde el request vive en {@link HostDelPedidoHttp}.
 *
 * @param subdominios    si el despliegue tiene prendidos los subdominios por tenant. Apagado, el
 *                       host no restringe nada: el sistema se comporta como antes del 09/12/2026
 * @param tipo           raiz, tenant o desconocido
 * @param slug           el subdominio, solo en {@link TipoDeHost#TENANT}
 * @param organizationId el tenant del host, solo en {@link TipoDeHost#TENANT}
 * @param nombreCentro   nombre del tenant, solo en {@link TipoDeHost#TENANT}
 */
public record HostDelPedido(
		boolean subdominios, TipoDeHost tipo, String slug, Long organizationId, String nombreCentro) {

	private static final HostDelPedido SIN_SUBDOMINIOS = new HostDelPedido(false, TipoDeHost.RAIZ, null, null, null);
	private static final HostDelPedido RAIZ = new HostDelPedido(true, TipoDeHost.RAIZ, null, null, null);
	private static final HostDelPedido DESCONOCIDO = new HostDelPedido(true, TipoDeHost.DESCONOCIDO, null, null, null);

	/** Subdominios apagados: el host no restringe nada. */
	public static HostDelPedido sinSubdominios() {
		return SIN_SUBDOMINIOS;
	}

	public static HostDelPedido raiz() {
		return RAIZ;
	}

	public static HostDelPedido desconocido() {
		return DESCONOCIDO;
	}

	public static HostDelPedido tenant(TenantPublico tenant) {
		return new HostDelPedido(true, TipoDeHost.TENANT, tenant.slug(), tenant.organizationId(), tenant.nombre());
	}

	/** Subdominio de un tenant (con los subdominios prendidos). */
	public boolean esTenant() {
		return subdominios && tipo == TipoDeHost.TENANT;
	}

	/** Dominio raiz con los subdominios prendidos: solo la plataforma opera aca. */
	public boolean esRaiz() {
		return subdominios && tipo == TipoDeHost.RAIZ;
	}

	/**
	 * Si el host deja operar sobre esa organizacion: sin subdominios o en la raiz, cualquiera; en el
	 * subdominio de un tenant, solo la suya.
	 */
	public boolean admiteOrganizacion(long organizacion) {
		return !esTenant() || organizationId == organizacion;
	}
}
