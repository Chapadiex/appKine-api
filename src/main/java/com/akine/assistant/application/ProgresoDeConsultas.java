package com.akine.assistant.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Los pasos de las consultas en curso, para que el cliente muestre qué está haciendo el asistente mientras espera
 * la respuesta (lo pregunta cada menos de un segundo).
 *
 * <p>Solo en memoria y por instancia: un pedido que cae en otra instancia ve una consulta sin pasos y el cliente
 * sigue con su espera genérica. Cada consulta es de la cuenta que la hizo y de su sede: otra cuenta no la encuentra.
 * Nada de esto va al log ni a la auditoría.
 */
@Component
public class ProgresoDeConsultas {

	/** Lo que se conserva una consulta terminada o abandonada. */
	static final Duration VIDA = Duration.ofMinutes(3);
	/** Tope de consultas abiertas a la vez: un cliente que inventa ids no llena la memoria. */
	static final int MAX_CONSULTAS = 500;
	static final int MAX_PASOS = 40;

	public record Progreso(List<String> pasos, boolean terminada) {
		static final Progreso VACIO = new Progreso(List.of(), false);
	}

	private record Clave(long accountId, long consultorioId, String consultaId) {
	}

	private static final class Estado {
		private final List<String> pasos = new ArrayList<>();
		private boolean terminada;
		private Instant tocada;

		Estado(Instant ahora) {
			this.tocada = ahora;
		}
	}

	private final Map<Clave, Estado> consultas = new ConcurrentHashMap<>();
	private final Clock clock;

	@Autowired
	public ProgresoDeConsultas() {
		this(Clock.systemUTC());
	}

	ProgresoDeConsultas(Clock clock) {
		this.clock = clock;
	}

	/**
	 * Abre la consulta y devuelve con qué avisar sus pasos. Sin id, o con el tope lleno, no se registra nada.
	 */
	public PasosDeLaConsulta abrir(long accountId, long consultorioId, String consultaId) {
		if (consultaId == null || consultaId.isBlank()) {
			return PasosDeLaConsulta.NINGUNO;
		}
		limpiar();
		if (consultas.size() >= MAX_CONSULTAS) {
			return PasosDeLaConsulta.NINGUNO;
		}
		Clave clave = new Clave(accountId, consultorioId, consultaId);
		Estado estado = new Estado(clock.instant());
		consultas.put(clave, estado);
		return paso -> {
			synchronized (estado) {
				if (estado.terminada || estado.pasos.size() >= MAX_PASOS || paso == null || paso.isBlank()) return;
				// El mismo paso seguido (dos búsquedas en la agenda) no se repite en pantalla.
				if (!estado.pasos.isEmpty() && estado.pasos.getLast().equals(paso)) return;
				estado.pasos.add(paso);
				estado.tocada = clock.instant();
			}
		};
	}

	/** La respuesta ya salió: se conserva un rato para la última consulta del cliente. */
	public void terminar(long accountId, long consultorioId, String consultaId) {
		if (consultaId == null) return;
		Estado estado = consultas.get(new Clave(accountId, consultorioId, consultaId));
		if (estado == null) return;
		synchronized (estado) {
			estado.terminada = true;
			estado.tocada = clock.instant();
		}
	}

	/** Los pasos hasta ahora; una consulta que no existe (o es de otra cuenta) vuelve sin pasos. */
	public Progreso de(long accountId, long consultorioId, String consultaId) {
		Estado estado = consultaId == null ? null : consultas.get(new Clave(accountId, consultorioId, consultaId));
		if (estado == null) return Progreso.VACIO;
		synchronized (estado) {
			return new Progreso(List.copyOf(estado.pasos), estado.terminada);
		}
	}

	private void limpiar() {
		Instant limite = clock.instant().minus(VIDA);
		consultas.values().removeIf(e -> {
			synchronized (e) {
				return e.tocada.isBefore(limite);
			}
		});
	}
}
