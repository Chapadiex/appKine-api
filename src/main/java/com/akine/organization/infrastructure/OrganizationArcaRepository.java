package com.akine.organization.infrastructure;

import java.util.Optional;

import com.akine.organization.domain.OrganizationArca;
import com.akine.organization.domain.port.OrganizationArcaRepositoryPort;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Acceso a {@code organization_arca}, propiedad del modulo {@code organization}. */
public interface OrganizationArcaRepository
		extends JpaRepository<OrganizationArca, Long>, OrganizationArcaRepositoryPort {

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from OrganizationArca a where a.organizationId = :organizationId")
	Optional<OrganizationArca> findForUpdateByOrganizationId(@Param("organizationId") Long organizationId);

	@Override
	@Modifying
	@Query(value = """
			INSERT INTO organization_arca (organization_id, ambiente, version, created_at, updated_at)
			VALUES (:organizationId, 'SIMULADO', 0, now(), now())
			ON CONFLICT (organization_id) DO NOTHING""", nativeQuery = true)
	void asegurarFila(@Param("organizationId") Long organizationId);
}
