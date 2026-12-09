package com.akine.platform.infrastructure.tenant;

import com.akine.platform.infrastructure.security.ResolutorDeIpDeCliente;
import com.akine.platform.spi.tenant.DirectorioDeTenants;
import com.akine.platform.spi.tenant.HostDelPedido;
import com.akine.platform.spi.tenant.HostDelPedidoHttp;
import com.akine.platform.spi.tenant.ReglasDeSlug;
import com.akine.platform.spi.tenant.TenantPublico;
import com.akine.platform.spi.tenant.TipoDeHost;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Host -> tenant (docs/diseno/multitenant-subdominios.md §3.4): el slug sale solo del Host, de un
 * solo nivel debajo del dominio base, y con los subdominios apagados el host no se mira.
 */
class ClasificadorDeHostTest {

	private static final ClasificadorDeHost CLASIFICADOR = new ClasificadorDeHost("akine.app", new ReglasDeSlug());
	private static final TenantPublico ACME = new TenantPublico(7L, "acme", "Centro Acme");

	@ParameterizedTest
	@CsvSource({
			"akine.app,                  RAIZ,        ",
			"AKINE.app:443,              RAIZ,        ",
			"acme.akine.app,             TENANT,      acme",
			"Acme.Akine.App:8080,        TENANT,      acme",
			"acme.akine.app.,            TENANT,      acme",
			"www.akine.app,              DESCONOCIDO, ",
			"api.akine.app,              DESCONOCIDO, ",
			"a.b.akine.app,              DESCONOCIDO, ",
			"acme.akine.app.evil.test,   DESCONOCIDO, ",
			"evilakine.app,              DESCONOCIDO, ",
			"localhost:8080,             DESCONOCIDO, ",
			"'[::1]:8080',               DESCONOCIDO, ",
			"ab.akine.app,               DESCONOCIDO, "
	})
	@DisplayName("Raiz, tenant de un nivel o desconocido; reservados y dos niveles nunca son tenant")
	void clasifica_el_host(String host, TipoDeHost tipo, String slug) {
		ClasificadorDeHost.Clasificacion c = CLASIFICADOR.clasificar(host);
		assertThat(c.tipo()).isEqualTo(tipo);
		assertThat(c.slug()).isEqualTo(slug);
	}

	@Test
	@DisplayName("CORS: raiz y subdominios validos por https, nunca otro dominio, http ni dos niveles")
	void origenes_de_tenant() {
		assertThat(CLASIFICADOR.esOrigenPermitido("https://acme.akine.app")).isTrue();
		assertThat(CLASIFICADOR.esOrigenPermitido("https://akine.app")).isTrue();
		assertThat(CLASIFICADOR.esOrigenPermitido("http://acme.akine.app")).isFalse();
		assertThat(CLASIFICADOR.esOrigenPermitido("https://a.b.akine.app")).isFalse();
		assertThat(CLASIFICADOR.esOrigenPermitido("https://www.akine.app")).isFalse();
		assertThat(CLASIFICADOR.esOrigenPermitido("https://akine.app.evil.test")).isFalse();
		assertThat(new ClasificadorDeHost("localhost", new ReglasDeSlug())
				.esOrigenPermitido("http://acme.localhost:4200")).isTrue();
	}

	@Test
	@DisplayName("Apagado, el filtro no mira el host y publica 'sin subdominios'")
	void apagado_no_mira_el_host() throws Exception {
		MockHttpServletRequest request = pedido("cualquiera.otro.test");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filtro(false, slug -> Optional.empty()).doFilter(request, response, new MockFilterChain());

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(HostDelPedidoHttp.de(request)).isEqualTo(HostDelPedido.sinSubdominios());
	}

	@Test
	@DisplayName("Prendido: subdominio existente publica el tenant; inexistente o ajeno responde 404")
	void prendido_resuelve_o_responde_404() throws Exception {
		MockHttpServletRequest acme = pedido("acme.akine.app");
		filtro(true, slug -> "acme".equals(slug) ? Optional.of(ACME) : Optional.empty())
				.doFilter(acme, new MockHttpServletResponse(), new MockFilterChain());
		assertThat(HostDelPedidoHttp.de(acme).organizationId()).isEqualTo(7L);

		for (String host : List.of("noexiste.akine.app", "otro.test")) {
			MockHttpServletResponse response = new MockHttpServletResponse();
			filtro(true, slug -> Optional.empty()).doFilter(pedido(host), response, new MockFilterChain());
			assertThat(response.getStatus()).as(host).isEqualTo(404);
		}
	}

	@Test
	@DisplayName("Un host legado (el historico del despliegue) sigue como un solo host con el flag prendido")
	void host_legado_sigue_como_un_solo_host() throws Exception {
		ClasificadorDeHost codyssey = new ClasificadorDeHost("codyssey.site", new ReglasDeSlug());
		DirectorioDeTenants vacio = new DirectorioDeTenants() {
			@Override
			public Optional<TenantPublico> porSlug(String slug) {
				return Optional.empty();
			}

			@Override
			public Optional<TenantPublico> porId(long organizationId) {
				return Optional.of(ACME);
			}
		};
		HostDelPedidoFilter filtro = new HostDelPedidoFilter(true, codyssey,
				new ResolutorDeHost(vacio, Duration.ofSeconds(60), Clock.systemUTC()), ResolutorDeIpDeCliente.sinProxies(),
				List.of("akine.codyssey.site"));
		MockHttpServletRequest request = pedido("akine.codyssey.site");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filtro.doFilter(request, response, new MockFilterChain());

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(HostDelPedidoHttp.de(request)).isEqualTo(HostDelPedido.sinSubdominios());
		// Y los enlaces de un centro van a su subdominio aunque la base publica sea el host historico.
		assertThat(new EnlacesPorSubdominio(true, "codyssey.site", vacio).base("https://akine.codyssey.site", 7L))
				.isEqualTo("https://acme.codyssey.site");
		assertThat(new EnlacesPorSubdominio(false, "codyssey.site", vacio).base("https://akine.codyssey.site", 7L))
				.isEqualTo("https://akine.codyssey.site");
	}

	@Test
	@DisplayName("X-Forwarded-Host solo se cree desde un proxy de confianza")
	void x_forwarded_host_solo_de_proxy_confiable() {
		MockHttpServletRequest request = pedido("akine.app");
		request.addHeader("X-Forwarded-Host", "acme.akine.app");
		request.setRemoteAddr("203.0.113.9");

		assertThat(filtro(true, s -> Optional.empty(), ResolutorDeIpDeCliente.sinProxies()).hostDe(request))
				.isEqualTo("akine.app");
		request.setRemoteAddr("10.0.0.2");
		assertThat(filtro(true, s -> Optional.empty(), ResolutorDeIpDeCliente.desde(List.of("10.0.0.0/8")))
				.hostDe(request)).isEqualTo("acme.akine.app");
	}

	private static MockHttpServletRequest pedido(String host) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/public/host-context");
		request.addHeader("Host", host);
		return request;
	}

	private static HostDelPedidoFilter filtro(boolean habilitado, java.util.function.Function<String, Optional<TenantPublico>> porSlug) {
		return filtro(habilitado, porSlug, ResolutorDeIpDeCliente.sinProxies());
	}

	private static HostDelPedidoFilter filtro(boolean habilitado,
			java.util.function.Function<String, Optional<TenantPublico>> porSlug, ResolutorDeIpDeCliente ips) {
		DirectorioDeTenants directorio = new DirectorioDeTenants() {
			@Override
			public Optional<TenantPublico> porSlug(String slug) {
				return porSlug.apply(slug);
			}

			@Override
			public Optional<TenantPublico> porId(long organizationId) {
				return Optional.empty();
			}
		};
		return new HostDelPedidoFilter(habilitado, CLASIFICADOR,
				new ResolutorDeHost(directorio, Duration.ofSeconds(60), Clock.systemUTC()), ips);
	}
}
