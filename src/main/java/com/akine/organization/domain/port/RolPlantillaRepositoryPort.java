package com.akine.organization.domain.port;

import com.akine.organization.domain.RoleCode;
import com.akine.organization.domain.RolPlantilla;

import java.util.Optional;

/** Acceso a {@code rol_plantilla}: a lo sumo una fila por centro y rol. */
public interface RolPlantillaRepositoryPort {

	Optional<RolPlantilla> findByOrganizationIdAndRoleCode(Long organizationId, RoleCode roleCode);

	/** Con flush: la respuesta lleva la version incrementada y el unique choca adentro del servicio. */
	RolPlantilla saveAndFlush(RolPlantilla plantilla);

	void delete(RolPlantilla plantilla);
}
