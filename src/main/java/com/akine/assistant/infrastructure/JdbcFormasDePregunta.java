package com.akine.assistant.infrastructure;

import com.akine.assistant.domain.port.FormasDePregunta;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

/** {@code asistente_forma_de_pregunta} por JDBC: un upsert que se commitea solo. */
@Repository
class JdbcFormasDePregunta implements FormasDePregunta {

	private final JdbcTemplate jdbc;

	JdbcFormasDePregunta(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void sumar(long organizationId, long consultorioId, String huella, boolean conHistorial,
			String herramientas, Instant ahora) {
		Timestamp t = Timestamp.from(ahora);
		jdbc.update("""
				INSERT INTO asistente_forma_de_pregunta AS f
				    (organization_id, consultorio_id, huella, con_historial, herramientas, veces,
				     primera_vez, ultima_vez)
				VALUES (?, ?, ?, ?, ?, 1, ?, ?)
				ON CONFLICT (organization_id, consultorio_id, huella, con_historial, herramientas)
				DO UPDATE SET veces = f.veces + 1, ultima_vez = EXCLUDED.ultima_vez""",
				organizationId, consultorioId, huella, conHistorial, herramientas, t, t);
	}
}
