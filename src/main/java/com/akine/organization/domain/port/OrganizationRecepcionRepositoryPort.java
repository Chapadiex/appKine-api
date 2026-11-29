package com.akine.organization.domain.port;

import java.util.Optional;

import com.akine.organization.domain.OrganizationRecepcion;

/** Acceso a {@code organization_recepcion}: a lo sumo una fila por tenant. */
public interface OrganizationRecepcionRepositoryPort {

	Optional<OrganizationRecepcion> findByOrganizationId(Long organizationId);

	/** Crea la fila con el cobro previo apagado si no existe ({@code ON CONFLICT DO NOTHING}). */
	void asegurarFila(Long organizationId);

	/** Con flush: la respuesta tiene que llevar la version ya incrementada. */
	OrganizationRecepcion saveAndFlush(OrganizationRecepcion recepcion);
}
