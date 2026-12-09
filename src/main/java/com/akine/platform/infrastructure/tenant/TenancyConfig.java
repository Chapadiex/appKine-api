package com.akine.platform.infrastructure.tenant;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.akine.platform.infrastructure.security.ResolutorDeIpDeCliente;
import com.akine.platform.spi.tenant.DirectorioDeTenants;
import com.akine.platform.spi.tenant.EnlacesPublicos;
import com.akine.platform.spi.tenant.ReglasDeSlug;

/**
 * Cableado de los subdominios por tenant (docs/diseno/multitenant-subdominios.md).
 *
 * <p>Mismo criterio que {@link TenantConfig}: el filtro se declara aca y su registro automatico en
 * el contenedor se apaga, para que corra una sola vez, dentro de la cadena de seguridad.
 */
@Configuration
@EnableConfigurationProperties(TenancyProperties.class)
public class TenancyConfig {

	private static final Logger log = LoggerFactory.getLogger(TenancyConfig.class);

	@Bean
	public ReglasDeSlug reglasDeSlug(TenancyProperties properties) {
		properties.validar();
		if (properties.isEnabled()) {
			log.info("Subdominios por tenant PRENDIDOS: dominio base {}", properties.dominioBaseNormalizado());
		}
		return new ReglasDeSlug(properties.getReservedSlugs());
	}

	@Bean
	ClasificadorDeHost clasificadorDeHost(TenancyProperties properties, ReglasDeSlug reglas) {
		// Con los subdominios apagados el dominio puede estar vacio: el clasificador existe pero nadie
		// lo consulta (el filtro y los origenes miran el flag primero).
		return new ClasificadorDeHost(properties.dominioBaseNormalizado(), reglas);
	}

	@Bean
	ResolutorDeHost resolutorDeHost(DirectorioDeTenants directorio, TenancyProperties properties) {
		return new ResolutorDeHost(directorio, properties.getCacheTtl(), Clock.systemUTC());
	}

	@Bean
	public HostDelPedidoFilter hostDelPedidoFilter(TenancyProperties properties, ClasificadorDeHost clasificador,
			ResolutorDeHost resolutor, ResolutorDeIpDeCliente ips) {
		return new HostDelPedidoFilter(properties.isEnabled(), clasificador, resolutor, ips,
				properties.getLegacyHosts());
	}

	@Bean
	public FilterRegistrationBean<HostDelPedidoFilter> hostDelPedidoFilterRegistration(HostDelPedidoFilter filtro) {
		FilterRegistrationBean<HostDelPedidoFilter> registro = new FilterRegistrationBean<>(filtro);
		registro.setEnabled(false);
		return registro;
	}

	@Bean
	public OrigenesDeTenant origenesDeTenant(TenancyProperties properties, ClasificadorDeHost clasificador) {
		return properties.isEnabled() ? new OrigenesDeTenant(clasificador) : OrigenesDeTenant.ninguno();
	}

	@Bean
	public EnlacesPublicos enlacesPublicos(TenancyProperties properties, DirectorioDeTenants directorio) {
		return new EnlacesPorSubdominio(properties.isEnabled(), properties.dominioBaseNormalizado(), directorio);
	}
}
