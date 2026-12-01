package com.akine.portal.infrastructure;

import com.akine.portal.domain.PortalAcceso;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PortalAccesoRepository
		extends JpaRepository<PortalAcceso, Long>, PortalRepositoryPorts.AccesoPort {

	@Override
	@Query("""
			select a from PortalAcceso a
			where a.organizationId = :org and a.personaId = :persona
			  and a.estado <> com.akine.portal.domain.EstadoDeAcceso.REVOCADO""")
	Optional<PortalAcceso> vivoDeLaPersona(@Param("org") long organizationId,
			@Param("persona") long personaId);

	@Query("""
			select a from PortalAcceso a
			where a.organizationId = :org and a.personaId = :persona
			order by a.id desc""")
	List<PortalAcceso> historialDeLaPersona(@Param("org") long organizationId,
			@Param("persona") long personaId);

	@Override
	default Optional<PortalAcceso> ultimoDeLaPersona(long organizationId, long personaId) {
		return historialDeLaPersona(organizationId, personaId).stream().findFirst();
	}

	@Override
	@Query("""
			select a from PortalAcceso a
			where a.organizationId = :org and a.accountId = :cuenta
			  and a.estado = com.akine.portal.domain.EstadoDeAcceso.ACTIVO""")
	Optional<PortalAcceso> activoDeLaCuenta(@Param("org") long organizationId,
			@Param("cuenta") long accountId);

	@Override
	@Query("""
			select a from PortalAcceso a
			where a.organizationId = :org and a.invitacionId = :invitacion""")
	Optional<PortalAcceso> porInvitacion(@Param("org") long organizationId,
			@Param("invitacion") long invitacionId);
}
