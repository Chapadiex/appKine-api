package com.akine.organization.domain.port;

import java.time.Instant;
import java.util.Optional;

/** {@code ia_workspace_del_centro}: el workspace de Anthropic del centro con IA integrada. */
public interface IaWorkspaceRepositoryPort {

	Optional<Workspace> buscar(long organizationId);

	/** Guarda o reemplaza el workspace del centro. */
	void guardar(long organizationId, String workspaceId, String nombre, Long creadoPor, Instant ahora);

	boolean borrar(long organizationId);

	/** El centro de cada workspace registrado (para atribuir el costo oficial que informa Anthropic). */
	java.util.Map<String, Long> centrosPorWorkspace();

	record Workspace(String workspaceId, String nombre, Instant creadoEn) {
	}
}
