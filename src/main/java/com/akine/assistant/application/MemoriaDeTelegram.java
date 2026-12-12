package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.OpcionDePersona;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Las ultimas preguntas de cada conversacion de Telegram, para que «¿y cuánto debe?» o «en efectivo»
 * se entiendan despues de «Juan Strudel pagó 4500» (docs/diseno/AKINE-telegram.md §4).
 *
 * <p>Es lo mismo que hace la pantalla del asistente: el servidor no guarda conversaciones y el cliente
 * manda en cada pregunta las {@link #MAX_TURNOS} anteriores, con el texto respondido y las personas
 * nombradas, nunca filas ({@link TurnoPrevio}). En Telegram el cliente es este servidor, asi que la
 * charla vive <b>en memoria</b>, por cuenta y chat, y se olvida sola tras {@link #OLVIDO} sin mensajes,
 * con {@code /nueva} o al reiniciar la API. Nada va a la base ni al log.
 *
 * <p>Los mensajes intermedios del bot ("Leyendo tu mensaje…") no entran: solo la pregunta y la
 * respuesta final.
 */
final class MemoriaDeTelegram {

	/** Los mismos turnos que manda la pantalla (MAX_TURNOS en charla-del-asistente). */
	static final int MAX_TURNOS = 5;
	static final Duration OLVIDO = Duration.ofMinutes(30);
	/** Los topes de TurnoPrevioRequest: lo que la pantalla tampoco puede mandar. */
	static final int MAX_PREGUNTA = 300;
	static final int MAX_RESPUESTA = 2500;
	static final int MAX_PERSONAS = 10;

	/** Un enlace a la ficha de una persona en el texto del agente o en el enlace de la respuesta. */
	private static final Pattern RUTA_DE_PERSONA = Pattern.compile("/(?:pacientes|personas)/(\\d+)(?=[/?#)\\]\\s]|$)");

	private final Map<String, Charla> charlas = new ConcurrentHashMap<>();

	/** Las preguntas anteriores de esa cuenta en ese chat, de la mas vieja a la mas nueva. */
	List<TurnoPrevio> de(long organizationId, long cuentaId, long chatId, Instant ahora) {
		Charla charla = charlas.get(clave(organizationId, cuentaId, chatId));
		if (charla == null || charla.olvidada(ahora)) {
			return List.of();
		}
		synchronized (charla) {
			return List.copyOf(charla.turnos);
		}
	}

	/** Suma una pregunta con lo que se le respondio; si ya hay {@link #MAX_TURNOS}, sale la mas vieja. */
	void recordar(long organizationId, long cuentaId, long chatId, String pregunta, RespuestaDelAsistente respuesta,
			Instant ahora) {
		if (pregunta == null || pregunta.isBlank() || respuesta == null) {
			return;
		}
		Charla charla = charlas.compute(clave(organizationId, cuentaId, chatId),
				(k, actual) -> actual == null || actual.olvidada(ahora) ? new Charla() : actual);
		TurnoPrevio turno = new TurnoPrevio(recortar(pregunta.strip(), MAX_PREGUNTA),
				recortar(respuesta.texto(), MAX_RESPUESTA), personasDe(respuesta));
		synchronized (charla) {
			charla.turnos.addLast(turno);
			while (charla.turnos.size() > MAX_TURNOS) {
				charla.turnos.removeFirst();
			}
			charla.ultima = ahora;
		}
	}

	/** {@code /nueva}: la proxima pregunta arranca sin contexto. */
	void olvidar(long organizationId, long cuentaId, long chatId) {
		charlas.remove(clave(organizationId, cuentaId, chatId));
	}

	void purgar(Instant ahora) {
		charlas.values().removeIf(c -> c.olvidada(ahora));
	}

	/**
	 * Las personas que nombro la respuesta, como las junta la pantalla (personasDeLaRespuesta): las
	 * opciones para elegir, la de la propuesta, las filas con {@code persona_id} y los enlaces a fichas.
	 * Son pistas: cada herramienta las vuelve a validar contra el tenant.
	 */
	static List<Long> personasDe(RespuestaDelAsistente respuesta) {
		Set<Long> ids = new LinkedHashSet<>();
		respuesta.opciones().stream().map(OpcionDePersona::personaId).forEach(ids::add);
		if (respuesta.accion() != null && respuesta.accion().tarjeta() != null
				&& respuesta.accion().tarjeta().persona() != null) {
			ids.add(respuesta.accion().tarjeta().persona());
		}
		for (Map<String, Object> fila : respuesta.filas()) {
			Object id = fila.containsKey("persona_id") ? fila.get("persona_id") : fila.get("personaId");
			if (id instanceof Number n && n.longValue() > 0) {
				ids.add(n.longValue());
			}
		}
		enlaces(respuesta.enlace(), ids);
		enlaces(respuesta.texto(), ids);
		List<Long> lista = new ArrayList<>(ids);
		return lista.size() <= MAX_PERSONAS ? lista : lista.subList(0, MAX_PERSONAS);
	}

	private static void enlaces(String texto, Set<Long> ids) {
		if (texto == null) {
			return;
		}
		Matcher m = RUTA_DE_PERSONA.matcher(texto);
		while (m.find()) {
			try {
				long id = Long.parseLong(m.group(1));
				if (id > 0) {
					ids.add(id);
				}
			}
			catch (NumberFormatException e) {
				// Un numero que no entra en un long no es un id.
			}
		}
	}

	private static String clave(long organizationId, long cuentaId, long chatId) {
		return organizationId + ":" + cuentaId + ":" + chatId;
	}

	private static String recortar(String texto, int maximo) {
		if (texto == null) {
			return null;
		}
		return texto.length() <= maximo ? texto : texto.substring(0, maximo);
	}

	private static final class Charla {
		private final Deque<TurnoPrevio> turnos = new ArrayDeque<>();
		private volatile Instant ultima = Instant.EPOCH;

		boolean olvidada(Instant ahora) {
			return ultima.plus(OLVIDO).isBefore(ahora);
		}
	}
}
