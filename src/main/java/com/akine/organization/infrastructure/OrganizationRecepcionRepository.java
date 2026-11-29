package com.akine.organization.infrastructure;

import com.akine.organization.domain.OrganizationRecepcion;
import com.akine.organization.domain.port.OrganizationRecepcionRepositoryPort;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Acceso a {@code organization_recepcion}, propiedad del modulo {@code organization}. */
public interface OrganizationRecepcionRepository
		extends JpaRepository<OrganizationRecepcion, Long>, OrganizationRecepcionRepositoryPort {

	@Override
	@Modifying
	@Query(value = """
			INSERT INTO organization_recepcion (organization_id, cobro_previo, version, created_at, updated_at)
			VALUES (:organizationId, 'APAGADO', 0, now(), now())
			ON CONFLICT (organization_id) DO NOTHING""", nativeQuery = true)
	void asegurarFila(@Param("organizationId") Long organizationId);
}
