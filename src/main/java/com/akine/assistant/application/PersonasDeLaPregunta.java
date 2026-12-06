package com.akine.assistant.application;

import com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Reconocimiento conservador: solo palabras completas del padrón, nunca subcadenas. */
final class PersonasDeLaPregunta {
	private static final Set<String> COMUNES = Set.of("paz", "luz", "rosa");
	private static final Set<String> NOMBRES = cargarNombres();
	record Hallazgo(List<Persona> confirmadas, List<Persona> posibles, List<Persona> parecidas) {}

	private static Set<String> cargarNombres() {
		try (var entrada = PersonasDeLaPregunta.class.getResourceAsStream("/asistente/nombres-frecuentes.txt")) {
			if (entrada == null) throw new IllegalStateException("Falta el diccionario de nombres");
			return Set.copyOf(palabras(new String(entrada.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
		} catch (java.io.IOException e) {
			throw new IllegalStateException("No se pudo leer el diccionario de nombres", e);
		}
	}

	static Hallazgo buscar(String pregunta, List<Persona> padron) {
		List<String> palabras = palabras(pregunta == null ? "" : pregunta);
		List<Persona> activas = padron.stream().filter(Persona::activa).toList();
		List<Persona> completas = activas.stream().filter(p -> coincide(p.nombre(), palabras, 1)
				&& coincide(p.apellido(), palabras, 1)).toList();
		if (!completas.isEmpty()) {
			boolean homonimos = completas.stream().map(p -> normalizar(p.nombre() + " " + p.apellido()))
					.distinct().count() == 1;
			return homonimos ? new Hallazgo(completas, List.of(), List.of())
					: new Hallazgo(List.of(), completas, List.of());
		}
		List<Persona> apellidos = activas.stream().filter(p -> !COMUNES.contains(normalizar(p.apellido()))
				&& coincide(p.apellido(), palabras, 1)).toList();
		if (!apellidos.isEmpty()) {
			Set<String> nombresConocidos = new java.util.HashSet<>(NOMBRES);
			padron.forEach(p -> nombresConocidos.addAll(palabras(p.nombre())));
			List<Persona> parecidas = apellidos.stream().filter(p -> palabras.stream().anyMatch(w ->
					nombresConocidos.contains(w) && !palabras(p.nombre()).contains(w)
							&& !palabras(p.apellido()).contains(w))).toList();
			if (!parecidas.isEmpty()) return new Hallazgo(List.of(), List.of(), parecidas);
			return apellidos.size() == 1 ? new Hallazgo(apellidos, List.of(), List.of())
					: new Hallazgo(List.of(), apellidos, List.of());
		}
		List<Persona> nombres = activas.stream().filter(p -> !COMUNES.contains(normalizar(p.nombre()))
				&& coincide(p.nombre(), palabras, 0)).toList();
		if (nombres.size() > 1) return new Hallazgo(List.of(), nombres, List.of());
		List<Persona> parecidas = activas.stream().filter(p -> palabras(p.apellido()).stream()
				.anyMatch(n -> n.length() >= 5 && palabras.stream().anyMatch(w -> distancia(n, w) == 2)))
				.toList();
		return new Hallazgo(List.of(), List.of(), parecidas);
	}

	private static final Set<String> VARIAS = Set.of("algun", "alguno", "alguna", "algunos", "algunas", "cualquier",
			"cualquiera", "todos", "todas", "ambos", "ambas", "cada", "quienes", "cuales");

	/**
	 * Varias personas posibles que comparten el mismo nombre o el mismo apellido (la pregunta dio un dato que no
	 * alcanza para elegir) y la pregunta no pide a varias: hay que preguntar a cuál.
	 */
	/** La pregunta pide por varias personas a la vez ("¿vino algún Juan?", "¿todos los López?"). */
	static boolean pideVarias(String pregunta, List<Persona> posibles) {
		List<String> texto = palabras(pregunta == null ? "" : pregunta);
		Set<String> nombres = new java.util.HashSet<>();
		posibles.forEach(p -> { nombres.addAll(palabras(p.nombre())); nombres.addAll(palabras(p.apellido())); });
		for (int i = 0; i < texto.size(); i++) {
			if (!VARIAS.contains(texto.get(i))) continue;
			if (SOLAS.contains(texto.get(i))) return true;
			// "algún turno de Juan" no pide varias personas; "algún Juan" o "todos los López" sí.
			for (int j = i + 1; j <= Math.min(i + 3, texto.size() - 1); j++) if (nombres.contains(texto.get(j))) return true;
		}
		return false;
	}

	/** Palabras que por sí solas hablan de varias personas; las demás tienen que ir con el nombre. */
	private static final Set<String> SOLAS = Set.of("ambos", "ambas", "quienes", "cuales");

	static boolean ambiguaSinPedirVarias(String pregunta, List<Persona> posibles) {
		if (posibles.size() < 2) return false;
		boolean mismoNombre = posibles.stream().map(p -> normalizar(p.nombre())).distinct().count() == 1;
		boolean mismoApellido = posibles.stream().map(p -> normalizar(p.apellido())).distinct().count() == 1;
		if (!mismoNombre && !mismoApellido) return false;
		return !pideVarias(pregunta, posibles);
	}

	private static boolean coincide(String nombre, List<String> pregunta, int tolerancia) {
		return palabras(nombre).stream().allMatch(n -> pregunta.stream().anyMatch(w -> n.equals(w)
				|| tolerancia > 0 && n.length() >= 5 && distancia(n, w) <= tolerancia));
	}

	private static List<String> palabras(String texto) {
		return Arrays.stream(normalizar(texto).split("[^a-z0-9]+")) .filter(s -> !s.isBlank()).toList();
	}

	private static String normalizar(String texto) {
		return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
				.toLowerCase(java.util.Locale.ROOT);
	}

	private static int distancia(String a, String b) {
		if (Math.abs(a.length() - b.length()) > 2) return 3;
		int[] anterior = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) anterior[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			int[] actual = new int[b.length() + 1];
			actual[0] = i;
			for (int j = 1; j <= b.length(); j++) actual[j] = Math.min(Math.min(actual[j - 1] + 1,
					anterior[j] + 1), anterior[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
			anterior = actual;
		}
		return anterior[b.length()];
	}
}
