package com.akine.platform.infrastructure.tenant;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Subdominios por tenant, bajo {@code akine.tenancy} (docs/diseno/multitenant-subdominios.md).
 *
 * <pre>
 * akine:
 *   tenancy:
 *     enabled: false            # AKINE_TENANCY_ENABLED
 *     base-domain: akine.app    # AKINE_BASE_DOMAIN
 *     reserved-slugs: intranet  # AKINE_TENANCY_RESERVED_SLUGS, se suman a los de ReglasDeSlug
 *     cache-ttl: 60s
 * </pre>
 *
 * <p>Apagado (el default) el host no se mira y el sistema se comporta como con un solo host.
 * Prendido sin dominio base la aplicacion no arranca: resolver tenants contra un dominio vacio
 * daria 404 a todo, y a la vista solo despues del despliegue.
 */
@ConfigurationProperties(prefix = "akine.tenancy")
public class TenancyProperties {

	private boolean enabled;

	/** Dominio raiz, sin esquema ni puerto: {@code akine.app}, o {@code localhost} en desarrollo. */
	private String baseDomain = "";

	/** Subdominios reservados del despliegue, ademas de la lista base. */
	private List<String> reservedSlugs = List.of();

	/**
	 * Hosts que siguen funcionando como un solo host aunque los subdominios esten prendidos: sin
	 * restriccion de host, exactamente como con el flag apagado. Para el host historico del despliegue
	 * (p. ej. {@code akine.codyssey.site}, con base {@code codyssey.site}) mientras convive con los
	 * subdominios de los centros. Su primer nivel tiene que ser reservado ({@code akine} lo es).
	 */
	private List<String> legacyHosts = List.of();

	/** Vida de una resolucion slug -> tenant en el cache, positiva o negativa. */
	private Duration cacheTtl = Duration.ofSeconds(60);

	/** Valida la combinacion al arrancar. */
	void validar() {
		if (!enabled) {
			return;
		}
		String dominio = dominioBaseNormalizado();
		if (dominio.isEmpty()) {
			throw new IllegalStateException("akine.tenancy.enabled=true exige akine.tenancy.base-domain "
					+ "(AKINE_BASE_DOMAIN): el dominio raiz, sin esquema ni puerto");
		}
		if (dominio.contains("/") || dominio.contains(":") || dominio.startsWith(".") || dominio.endsWith(".")) {
			throw new IllegalStateException("akine.tenancy.base-domain (AKINE_BASE_DOMAIN) tiene que ser un "
					+ "dominio sin esquema, puerto ni barra: '" + baseDomain + "'");
		}
	}

	/** El dominio base en minusculas y sin espacios. */
	String dominioBaseNormalizado() {
		return baseDomain == null ? "" : baseDomain.strip().toLowerCase(Locale.ROOT);
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getBaseDomain() {
		return baseDomain;
	}

	public void setBaseDomain(String baseDomain) {
		this.baseDomain = baseDomain;
	}

	public List<String> getReservedSlugs() {
		return reservedSlugs;
	}

	public void setReservedSlugs(List<String> reservedSlugs) {
		this.reservedSlugs = reservedSlugs == null ? List.of() : reservedSlugs;
	}

	public List<String> getLegacyHosts() {
		return legacyHosts;
	}

	public void setLegacyHosts(List<String> legacyHosts) {
		this.legacyHosts = legacyHosts == null ? List.of() : legacyHosts;
	}

	public Duration getCacheTtl() {
		return cacheTtl;
	}

	public void setCacheTtl(Duration cacheTtl) {
		this.cacheTtl = cacheTtl;
	}
}
