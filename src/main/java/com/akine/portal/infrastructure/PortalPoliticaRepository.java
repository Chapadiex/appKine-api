package com.akine.portal.infrastructure;

import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface PortalPoliticaRepository
		extends JpaRepository<PortalPolitica, Long>, PortalRepositoryPorts.PoliticaPort {

	@Override
	default Optional<PortalPolitica> de(long organizationId) {
		return findById(organizationId);
	}

	@Query(value = "SELECT oferta_id FROM portal_oferta WHERE organization_id = :org", nativeQuery = true)
	List<Long> ofertas(@Param("org") long organizationId);

	@Override
	default Set<Long> ofertasReservables(long organizationId) {
		return new HashSet<>(ofertas(organizationId));
	}

	@Modifying
	@Query(value = "DELETE FROM portal_oferta WHERE organization_id = :org", nativeQuery = true)
	void borrarOfertas(@Param("org") long organizationId);

	@Modifying
	@Query(value = """
			INSERT INTO portal_oferta (organization_id, oferta_id, created_at)
			VALUES (:org, :oferta, now()) ON CONFLICT DO NOTHING""", nativeQuery = true)
	void agregarOferta(@Param("org") long organizationId, @Param("oferta") long ofertaId);

	/** Es configuracion, no historia: reemplazar la lista no borra informacion historica relevante. */
	@Override
	default void reemplazarOfertas(long organizationId, Collection<Long> ofertaIds) {
		borrarOfertas(organizationId);
		ofertaIds.forEach(id -> agregarOferta(organizationId, id));
	}
}
