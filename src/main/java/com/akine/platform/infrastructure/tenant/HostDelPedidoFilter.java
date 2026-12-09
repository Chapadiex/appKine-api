package com.akine.platform.infrastructure.tenant;

import java.io.IOException;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import com.akine.platform.infrastructure.security.FallaEnFiltro;
import com.akine.platform.infrastructure.security.RequestPaths;
import com.akine.platform.infrastructure.security.ResolutorDeIpDeCliente;
import com.akine.platform.spi.tenant.HostDelPedido;
import com.akine.platform.spi.tenant.HostDelPedidoHttp;
import com.akine.platform.spi.tenant.TenantPublico;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Host -> tenant, una vez por request y antes que cualquier otra pieza de la cadena
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <ul>
 *   <li><b>Subdominios apagados:</b> publica {@link HostDelPedido#sinSubdominios()} y no mira nada.</li>
 *   <li><b>Raiz:</b> publica {@link HostDelPedido#raiz()}.</li>
 *   <li><b>Subdominio de un tenant vigente:</b> publica el tenant.</li>
 *   <li><b>Subdominio que no es de nadie, o host desconocido:</b> 404, salvo {@code /actuator}, para
 *       que los probes del orquestador —que entran por {@code localhost} o por el nombre del
 *       contenedor— sigan respondiendo.</li>
 * </ul>
 *
 * <p><b>De donde sale el host.</b> De {@code Host}. {@code X-Forwarded-Host} se cree solo si el peer
 * del socket es un proxy de confianza ({@code AKINE_TRUSTED_PROXIES}), con la misma regla que
 * {@code X-Forwarded-For}: de cualquier otro, esa cabecera la escribe el cliente y creerle seria
 * dejarlo elegir el tenant. El slug nunca sale de ningun otro header, del query ni del cuerpo.
 *
 * <p>Va antes del rate limit a proposito: un subdominio inexistente no gasta el cupo de nadie.
 */
public class HostDelPedidoFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(HostDelPedidoFilter.class);

	static final String X_FORWARDED_HOST = "X-Forwarded-Host";

	private final boolean habilitado;
	private final ClasificadorDeHost clasificador;
	private final ResolutorDeHost resolutor;
	private final ResolutorDeIpDeCliente ips;
	private final java.util.Set<String> hostsLegados;

	HostDelPedidoFilter(boolean habilitado, ClasificadorDeHost clasificador, ResolutorDeHost resolutor,
			ResolutorDeIpDeCliente ips) {
		this(habilitado, clasificador, resolutor, ips, java.util.List.of());
	}

	/** @param hostsLegados hosts que siguen como un solo host (akine.tenancy.legacy-hosts) */
	HostDelPedidoFilter(boolean habilitado, ClasificadorDeHost clasificador, ResolutorDeHost resolutor,
			ResolutorDeIpDeCliente ips, java.util.List<String> hostsLegados) {
		this.hostsLegados = hostsLegados.stream().map(ClasificadorDeHost::sinPuerto)
				.filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toUnmodifiableSet());
		this.habilitado = habilitado;
		this.clasificador = clasificador;
		this.resolutor = resolutor;
		this.ips = ips;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (!habilitado) {
			HostDelPedidoHttp.publicar(request, HostDelPedido.sinSubdominios());
			chain.doFilter(request, response);
			return;
		}

		String host = hostDe(request);
		if (hostsLegados.contains(ClasificadorDeHost.sinPuerto(host))) {
			// Host historico: todo como con un solo host, sin restriccion de host.
			HostDelPedidoHttp.publicar(request, HostDelPedido.sinSubdominios());
			chain.doFilter(request, response);
			return;
		}
		ClasificadorDeHost.Clasificacion clasificacion = clasificador.clasificar(host);
		HostDelPedido resuelto;
		switch (clasificacion.tipo()) {
			case RAIZ -> resuelto = HostDelPedido.raiz();
			case TENANT -> {
				Optional<TenantPublico> tenant;
				try {
					tenant = resolutor.resolver(clasificacion.slug());
				} catch (RuntimeException falla) {
					FallaEnFiltro.responder(request, response, falla);
					return;
				}
				resuelto = tenant.map(HostDelPedido::tenant).orElse(null);
			}
			default -> resuelto = null;
		}

		if (resuelto == null) {
			if (esActuator(request)) {
				HostDelPedidoHttp.publicar(request, HostDelPedido.desconocido());
				chain.doFilter(request, response);
				return;
			}
			// Un subdominio sin tenant y un host ajeno responden lo mismo: no hay nada aca.
			log.debug("Host sin tenant: host={} tipo={}", host, clasificacion.tipo());
			ProblemaEnFiltro.noEncontrado(request, response);
			return;
		}

		HostDelPedidoHttp.publicar(request, resuelto);
		chain.doFilter(request, response);
	}

	/** {@code X-Forwarded-Host} (su primer valor) solo detras de un proxy de confianza. */
	String hostDe(HttpServletRequest request) {
		if (ips.esPeerConfiable(request)) {
			String reenviado = request.getHeader(X_FORWARDED_HOST);
			if (reenviado != null && !reenviado.isBlank()) {
				int coma = reenviado.indexOf(',');
				return (coma < 0 ? reenviado : reenviado.substring(0, coma)).strip();
			}
		}
		String host = request.getHeader("Host");
		return host == null || host.isBlank() ? request.getServerName() : host;
	}

	private static boolean esActuator(HttpServletRequest request) {
		String ruta = RequestPaths.de(request);
		return ruta.equals("/actuator") || ruta.startsWith("/actuator/");
	}
}
