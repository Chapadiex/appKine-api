package com.akine.organization.infrastructure;

import com.akine.organization.domain.port.IaTareaLockPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

/** {@code ia_tarea_lock} por JDBC: un lease que se toma con una sola sentencia atomica. */
@Repository
class IaTareaLockRepository implements IaTareaLockPort {

	private final JdbcTemplate jdbc;

	IaTareaLockRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean tomar(String nombre, String nodo, Instant ahora, Duration duracion) {
		// El UPDATE solo corre si el lease venció o ya era de este nodo: con dos nodos a la vez, gana uno.
		return jdbc.update("""
				INSERT INTO ia_tarea_lock (nombre, bloqueado_hasta, nodo) VALUES (?, ?, ?)
				ON CONFLICT (nombre) DO UPDATE SET bloqueado_hasta = EXCLUDED.bloqueado_hasta, nodo = EXCLUDED.nodo
				 WHERE ia_tarea_lock.bloqueado_hasta <= ? OR ia_tarea_lock.nodo = EXCLUDED.nodo""",
				nombre, Timestamp.from(ahora.plus(duracion)), nodo, Timestamp.from(ahora)) > 0;
	}

	@Override
	public void soltar(String nombre, String nodo) {
		jdbc.update("UPDATE ia_tarea_lock SET bloqueado_hasta = ? WHERE nombre = ? AND nodo = ?",
				Timestamp.from(Instant.EPOCH), nombre, nodo);
	}
}
