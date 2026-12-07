package com.akine.person.infrastructure;

import com.akine.assistant.spi.NombresDePersonasDeOrganizacion;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class NombresDePersonasDeOrganizacionAdapter implements NombresDePersonasDeOrganizacion {
	private final JdbcTemplate jdbc;

	public NombresDePersonasDeOrganizacionAdapter(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Persona> personas(long organizationId) {
		return jdbc.query("select p.id, p.nombre, p.apellido, p.active and p.deleted_at is null, "
				+ "exists (select 1 from perfil_paciente pp where pp.organization_id = p.organization_id "
				+ "and pp.persona_id = p.id and pp.active = true and pp.deleted_at is null) "
				+ "from persona p where p.organization_id = ?",
				(rs, fila) -> new Persona(rs.getLong(1), rs.getString(2), rs.getString(3),
						rs.getBoolean(4), rs.getBoolean(5)), organizationId);
	}
}
