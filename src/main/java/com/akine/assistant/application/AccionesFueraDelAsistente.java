package com.akine.assistant.application;

import com.akine.platform.spi.listado.TextoDeBusqueda;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pedidos de una acción que el asistente no hace (docs/diseno/AKINE-asistente-acciones.md, "No-objetivos"): dar,
 * cancelar o reprogramar turnos, abrir o cerrar la caja, anular un cobro. No se le pasan al modelo: sin una acción
 * que proponer, buscaba datos parecidos (la disponibilidad para "agendá un turno") y la respuesta no decía que no
 * podía. El agente responde que no lo hace y cita del manual cómo se hace en la pantalla.
 *
 * <p>Solo cuenta un pedido: un imperativo ("agendale", "cancelá"), o "podés / quiero / necesito" + infinitivo. Una
 * pregunta por lo que pasó ("¿canceló el turno?", "¿cuándo hay lugar?") sigue siendo una consulta de datos.
 */
final class AccionesFueraDelAsistente {

	/** Qué se pidió (para decirlo), qué buscar en el manual y el título del pasaje que lo explica. */
	record Pedido(String que, String busqueda, String pasaje) {
	}

	private record Regla(Pattern verbo, Pattern objeto, Pedido pedido) {
	}

	/** Imperativo con pronombre: no se confunde con un sustantivo ni con un pasado. */
	private static final String CLITICO = "(le|les|me|lo|la|nos)";
	private static final String PIDE = "(podes|podrias|puedes|podria|podra|me ayudas a|ayudame a|quiero|quisiera|queria|necesito|hay que|tenes que)\\s+";

	private static Pattern verbos(String raices) {
		return verbos(raices, null);
	}

	/** "agendale", "podés agendar", "quiero agendarle"; {@code extra}: formas sueltas ("dale"). */
	private static Pattern verbos(String raices, String extra) {
		return Pattern.compile("\\b(" + raices + ")(a|e|i)" + CLITICO + "\\b|\\b" + PIDE + "(" + raices + ")(ar|er|ir)" + CLITICO + "?\\b"
				+ (extra == null ? "" : "|\\b(" + extra + ")\\b"));
	}

	private static final Pattern IMPERATIVO_CON_TILDE = Pattern.compile(
			"(?<!\\p{L})((agend|reserv|sac|cancel|anul|reprogram|carg|anot|cre|cerr|d)á|mové|(abr|correg)í)(?!\\p{L})");

	private static final List<Regla> REGLAS = List.of(
			new Regla(verbos("agend|reserv|sac|carg|anot|cre", "dale|dame|darle|darme|" + PIDE + "dar(le|me)?"), Pattern.compile("\\bturnos?\\b"),
					new Pedido("dar turnos", "cómo dar un turno a un paciente", "Dar un turno a un paciente")),
			new Regla(verbos("cancel|anul|borr|elimin"), Pattern.compile("\\bturnos?\\b"),
					new Pedido("cancelar turnos", "cómo cancelar un turno", "Reprogramar un turno")),
			new Regla(verbos("reprogram|mov|cambi"), Pattern.compile("\\bturnos?\\b"),
					new Pedido("reprogramar turnos", "cómo reprogramar un turno", "Reprogramar un turno")),
			new Regla(verbos("abr"), Pattern.compile("\\bcaja\\b"),
					new Pedido("abrir la caja", "cómo abrir la caja", "Abrir la caja")),
			new Regla(verbos("cerr|arque"), Pattern.compile("\\bcaja\\b"),
					new Pedido("cerrar la caja", "cómo arquear y cerrar la caja", "Arquear y cerrar la caja")),
			new Regla(verbos("anul|corrig|correg|revert|devolv|reintegr"), Pattern.compile("\\b(cobros?|pagos?)\\b"),
					new Pedido("anular ni corregir cobros", "cómo anular o reintegrar un cobro", "Ver, anular o reintegrar un cobro")));

	private AccionesFueraDelAsistente() {
	}

	static Optional<Pedido> de(String pregunta) {
		if (pregunta == null || pregunta.isBlank()) return Optional.empty();
		String plegada = TextoDeBusqueda.plegar(pregunta);
		String conTilde = pregunta.toLowerCase(java.util.Locale.ROOT);
		for (Regla regla : REGLAS) {
			if (!regla.objeto().matcher(plegada).find()) continue;
			Matcher verbo = regla.verbo().matcher(plegada);
			if (verbo.find()) return Optional.of(regla.pedido());
		}
		// "agendá un turno", "cancelá el turno de las 10": el imperativo sin pronombre solo se reconoce con tilde.
		Matcher tilde = IMPERATIVO_CON_TILDE.matcher(conTilde);
		if (tilde.find()) {
			// "agendá" → "agendale": el mismo imperativo, ya reconocido por las reglas.
			String conPronombre = TextoDeBusqueda.plegar(tilde.group()) + "le";
			for (Regla regla : REGLAS) {
				if (regla.objeto().matcher(plegada).find() && regla.verbo().matcher(conPronombre).find()) return Optional.of(regla.pedido());
			}
		}
		return Optional.empty();
	}
}
