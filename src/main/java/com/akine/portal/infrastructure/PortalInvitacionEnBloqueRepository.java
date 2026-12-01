package com.akine.portal.infrastructure;

import com.akine.portal.domain.PortalInvitacionEnBloque;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PortalInvitacionEnBloqueRepository
		extends JpaRepository<PortalInvitacionEnBloque, Long>, PortalRepositoryPorts.InvitacionEnBloquePort {

	@Query(value = """
			SELECT * FROM portal_invitacion_en_bloque WHERE organization_id = :org
			 ORDER BY id DESC LIMIT 1""", nativeQuery = true)
	Optional<PortalInvitacionEnBloque> ultimo(@Param("org") long organizationId);

	@Override
	default Optional<PortalInvitacionEnBloque> ultimoDe(long organizationId) {
		return ultimo(organizationId);
	}

	@Override
	default Optional<PortalInvitacionEnBloque> porId(long id) {
		return findById(id);
	}

	@Override
	@Query(value = """
			SELECT * FROM portal_invitacion_en_bloque WHERE estado = 'EN_CURSO'
			 ORDER BY updated_at, id LIMIT 1 FOR UPDATE SKIP LOCKED""", nativeQuery = true)
	Optional<PortalInvitacionEnBloque> tomarUnoEnCurso();
}
