package com.akine.assistant.application;

/** Los proveedores del agente para un centro: los que eligio, o los del servidor. */
@FunctionalInterface
public interface ProveedoresPorCentro {

	/** @param organizationId {@code null} si la consulta no tiene organizacion: los del servidor */
	ProveedoresDelAgente para(Long organizationId);

	/** Los mismos para todos. */
	static ProveedoresPorCentro fijos(ProveedoresDelAgente proveedores) {
		return organizationId -> proveedores;
	}
}
