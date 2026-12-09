package com.akine.organization.infrastructure.tenant;

import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.platform.spi.tenant.DirectorioDeTenants;
import com.akine.platform.spi.tenant.TenantPublico;

/**
 * Implementacion de {@link DirectorioDeTenants}: el subdominio de cada centro
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p>Solo organizaciones vigentes: una dada de baja no tiene subdominio y su host responde 404, sin
 * tocar ninguno de sus datos. Nunca devuelve la entity, solo el record del {@code spi}.
 */
@Component
public class OrganizationDirectorioDeTenants implements DirectorioDeTenants {

	private final OrganizationRepositoryPort organizationRepository;

	public OrganizationDirectorioDeTenants(OrganizationRepositoryPort organizationRepository) {
		this.organizationRepository = organizationRepository;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<TenantPublico> porSlug(String slug) {
		if (slug == null || slug.isBlank()) {
			return Optional.empty();
		}
		return organizationRepository.findBySlug(slug)
				.filter(Organization::isActive)
				// akine_ci compara sin mayusculas ni tildes: se exige ademas la igualdad exacta, para
				// que un host resuelva solo con el slug tal cual quedo guardado.
				.filter(organizacion -> organizacion.getSlug().equals(slug))
				.map(OrganizationDirectorioDeTenants::publico);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<TenantPublico> porId(long organizationId) {
		return organizationRepository.findByIdAndActiveTrue(organizationId)
				.map(OrganizationDirectorioDeTenants::publico);
	}

	private static TenantPublico publico(Organization organizacion) {
		return new TenantPublico(organizacion.getId(), organizacion.getSlug(), organizacion.getName());
	}
}
