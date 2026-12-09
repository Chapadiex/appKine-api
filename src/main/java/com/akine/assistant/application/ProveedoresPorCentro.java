package com.akine.assistant.application;

import com.akine.assistant.domain.exception.AsistenteSinServicioException;

/** El proveedor del agente de cada centro: el que corresponde a su plan. */
@FunctionalInterface
public interface ProveedoresPorCentro {

	/**
	 * @param organizationId {@code null} si la consulta no tiene organizacion: no hay servicio
	 * @throws AsistenteSinServicioException si el centro no tiene con que responder (503)
	 */
	ProveedoresDelAgente para(Long organizationId);

	/** Los mismos para todos. */
	static ProveedoresPorCentro fijos(ProveedoresDelAgente proveedores) {
		return organizationId -> proveedores;
	}
}
