package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

@Repository
class IaWorkspaceRepository implements IaWorkspaceRepositoryPort {

	private final JdbcTemplate jdbc;

	IaWorkspaceRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Workspace> buscar(long organizationId) {
		return jdbc.query("SELECT workspace_id, nombre, creado_en FROM ia_workspace_del_centro WHERE organization_id = ?",
				(rs, n) -> new Workspace(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()),
				organizationId).stream().findFirst();
	}

	@Override
	public void guardar(long organizationId, String workspaceId, String nombre, Long creadoPor, Instant ahora) {
		jdbc.update("""
				INSERT INTO ia_workspace_del_centro (organization_id, workspace_id, nombre, creado_por, creado_en)
				VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (organization_id) DO UPDATE SET workspace_id = EXCLUDED.workspace_id,
				    nombre = EXCLUDED.nombre, creado_por = EXCLUDED.creado_por, creado_en = EXCLUDED.creado_en""",
				organizationId, workspaceId, nombre, creadoPor, Timestamp.from(ahora));
	}

	@Override
	public boolean borrar(long organizationId) {
		return jdbc.update("DELETE FROM ia_workspace_del_centro WHERE organization_id = ?", organizationId) > 0;
	}

	@Override
	public java.util.Map<String, Long> centrosPorWorkspace() {
		java.util.Map<String, Long> mapa = new java.util.HashMap<>();
		jdbc.query("SELECT workspace_id, organization_id FROM ia_workspace_del_centro",
				rs -> {
					mapa.put(rs.getString(1), rs.getLong(2));
				});
		return mapa;
	}
}
