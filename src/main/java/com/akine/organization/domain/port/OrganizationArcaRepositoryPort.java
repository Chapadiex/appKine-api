package com.akine.organization.domain.port;

import java.util.Optional;

import com.akine.organization.domain.OrganizationArca;

/** Acceso a {@code organization_arca}: a lo sumo una fila por tenant. */
public interface OrganizationArcaRepositoryPort {

	Optional<OrganizationArca> findByOrganizationId(Long organizationId);

	/**
	 * La fila tomada {@code FOR UPDATE}: serializa la prueba de conexion, que puede pedir un ticket a
	 * WSAA (dos pedidos a la vez y ARCA rechaza el segundo).
	 */
	Optional<OrganizationArca> findForUpdateByOrganizationId(Long organizationId);

	/** Crea la fila en SIMULADO si no existe ({@code ON CONFLICT DO NOTHING}). */
	void asegurarFila(Long organizationId);

	/** Con flush: la respuesta tiene que llevar la version ya incrementada. */
	OrganizationArca saveAndFlush(OrganizationArca arca);
}
