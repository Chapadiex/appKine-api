package com.akine.assistant.application;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lo que el dictado dijo y ninguna cita aceptada cubre, para sumarlo a observaciones sin perderlo.
 *
 * <p>La cobertura es por <b>posicion</b>: una palabra esta cubierta solo si cae dentro de la cita de un
 * item aceptado, en el lugar del dictado donde esa cita se dijo. Que la misma palabra aparezca en otra
 * cita no la cubre (la evaluacion si compara por palabras: {@link ControlDelDictado#sinUbicar}). Cada
 * <b>corrida de palabras</b> con contenido que ninguna cita cubre ("pesa setenta y dos kilos y medio"
 * cuando el peso no se acepto) vuelve como observacion, tal cual se dijo, desde la primera palabra sin
 * cubrir hasta la ultima, sin pasar de un separador ni de la cita siguiente y sin partir palabras.
 *
 * <p>Los conectores y las muletillas ("y", "o sea", "eh", "bueno") no hacen una observacion por si solos
 * y se recortan de los bordes de cada tramo.
 */
final class CoberturaDeLaFicha {

	private static final Pattern SEPARADOR = Pattern.compile("[.;:,\\n]");

	/** Relleno del habla: no cuenta como contenido aunque tenga cuatro letras o mas. */
	static final Set<String> RELLENO = Set.of("bueno", "sea", "dale", "ehh", "mmm", "ajá", "aja",
			"menos", "reconoce", "reconocio", "aclara", "indica", "manifiesta");

	/** Hasta cuantas palabras puede haber entre dos tramos para pegarlos: mas seria repetir lo ya cargado. */
	private static final int HUECO_MAXIMO = 4;
	private static final Pattern FIN_DE_FRASE = Pattern.compile("[.;!?\\n]");

	/** Se recortan del inicio y del final de un tramo. */
	static final Set<String> CONECTORES = Set.of("y", "e", "o", "u", "ni", "pero", "eh", "ehh", "em", "mm",
			"mmm", "este", "bueno", "sea", "entonces", "tambien", "ademas");

	/** Etiquetas de seccion y muletillas puras: no llevan informacion, un tramo hecho solo de ellas se descarta. */
	private static final Set<String> ETIQUETAS = Set.of("antecedentes", "antecedente", "datos", "dato", "ocupacion",
			"paciente", "pacientes", "la", "el", "es", "senor", "senora", "senorita", "un", "una", "uno", "1", "se", "llama",
			"nombre", "edad", "motivo", "consulta", "de", "del", "que", "a", "ver", "digamos", "mira", "vea", "claro", "no", "si");

	/** Palabras que cambian el sentido: un tramo con alguna nunca se descarta por ser "generico". */
	private static final Set<String> MODIFICADORES = Set.of("mas", "menos", "poco", "poca", "mucho", "mucha", "nada",
			"no", "nunca", "sin", "casi", "muy", "tampoco", "siempre", "aproximadamente", "tal", "vez", "quizas",
			"capaz", "viene", "pasada", "pasado", "proxima", "proximo");

	private CoberturaDeLaFicha() {
	}

	private record Tramo(int inicio, int fin, String texto) {
	}

	/**
	 * @param rangos {@code [inicio, fin)} de cada cita aceptada, en unidades de {@link TextoDeDictado#unidades}
	 * @return los tramos del dictado, tal como se dijeron, en el orden en que se dijeron
	 */
	static List<String> sinUbicar(String dictado, List<int[]> rangos) {
		List<Tramo> tramos = new ArrayList<>();
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);

		// Una palabra esta cubierta solo si cae, por POSICION, dentro de una cita aceptada: que la misma
		// palabra aparezca en otra cita ("infarto" en una frase del padre) no cubre esta frase.
		BitSet cubierta = new BitSet(unidades.size());
		for (int[] rango : rangos) {
			cubierta.set(rango[0], rango[1]);
		}
		int i = 0;
		while (i < unidades.size()) {
			if (cubierta.get(i)) {
				i++;
				continue;
			}
			int fin = i;
			while (fin + 1 < unidades.size() && !cubierta.get(fin + 1)
					&& !hayCorteEntre(dictado, unidades.get(fin), unidades.get(fin + 1))) {
				fin++;
			}
			agregarTramo(dictado, unidades.subList(i, fin + 1), tramos);
			i = fin + 1;
		}
		tramos.sort(java.util.Comparator.comparingInt(Tramo::inicio));
		return juntarLosDeUnaFrase(dictado, unidades, cubierta, pegarLosDebiles(dictado, unidades, cubierta, tramos))
				.stream().map(Tramo::texto).toList();
	}

	/** Una palabra que dice algo: ni un numero, ni relleno, ni un verbo o tipo generico ("colocaron", "operacion"). */
	private static boolean contenidoReal(String palabra) {
		return conContenido(palabra) && !palabra.chars().allMatch(Character::isDigit)
				&& !CatalogoDeLaFicha.esGenerica(palabra);
	}

	/**
	 * Un tramo sin una palabra con contenido propio (solo numeros, conectores o verbos genericos: "en 2022",
	 * "Le colocaron una") no es una observacion: se pega al tramo de al lado de su misma frase, si esta cerca
	 * (el texto va de uno al otro, tal cual se dijo). Si no tiene vecino, se descarta cuando es puro conector y
	 * se conserva si trae un numero: lo que tiene contenido nunca se pierde.
	 */
	private static List<Tramo> pegarLosDebiles(String dictado, List<TextoDeDictado.Unidad> unidades,
			BitSet cubierta, List<Tramo> tramos) {
		List<Tramo> resultado = new ArrayList<>();
		for (int i = 0; i < tramos.size(); i++) {
			Tramo t = tramos.get(i);
			if (esDebil(t)) {
				// Etiqueta de seccion, muletilla o verbo generico pegado a una cita: no tiene informacion.
				if (esEtiqueta(t) || esVerboGenericoDeUnaCita(dictado, unidades, cubierta, t)) {
					continue;
				}
				Tramo anterior = resultado.isEmpty() ? null : resultado.get(resultado.size() - 1);
				Tramo siguiente = i + 1 < tramos.size() ? tramos.get(i + 1) : null;
				if (anterior != null && vecinos(dictado, unidades, cubierta, anterior, t)) {
					resultado.set(resultado.size() - 1,
							new Tramo(anterior.inicio(), t.fin(), dictado.substring(anterior.inicio(), t.fin())));
					continue;
				}
				if (siguiente != null && vecinos(dictado, unidades, cubierta, t, siguiente)) {
					tramos.set(i + 1, new Tramo(t.inicio(), siguiente.fin(), dictado.substring(t.inicio(), siguiente.fin())));
					continue;
				}
				// Sin vecino: sale como observacion propia, con la palabra con contenido anterior que la ancle.
				t = conAnclaje(dictado, unidades, cubierta, t);
			}
			resultado.add(t);
		}
		return resultado;
	}

	/**
	 * Los tramos de una misma frase que quedan separados solo por conectores, puntuacion o relleno (nada de
	 * lo que haya en el medio esta dentro de una cita aceptada) se juntan en una observacion, con el texto
	 * tal cual se dijo del primero al ultimo.
	 */
	private static List<Tramo> juntarLosDeUnaFrase(String dictado, List<TextoDeDictado.Unidad> unidades,
			BitSet cubierta, List<Tramo> tramos) {
		List<Tramo> resultado = new ArrayList<>();
		for (Tramo t : tramos) {
			Tramo anterior = resultado.isEmpty() ? null : resultado.get(resultado.size() - 1);
			if (anterior != null && t.inicio() >= anterior.fin()
					&& !FIN_DE_FRASE.matcher(dictado.substring(anterior.fin(), t.inicio())).find()
					&& sinCitaEntre(unidades, cubierta, anterior.fin(), t.inicio())) {
				resultado.set(resultado.size() - 1,
						new Tramo(anterior.inicio(), t.fin(), dictado.substring(anterior.inicio(), t.fin())));
			} else {
				resultado.add(t);
			}
		}
		return resultado;
	}

	private static boolean sinCitaEntre(List<TextoDeDictado.Unidad> unidades, BitSet cubierta, int desde, int hasta) {
		for (int i = 0; i < unidades.size(); i++) {
			TextoDeDictado.Unidad u = unidades.get(i);
			if (u.inicio() >= desde && u.fin() <= hasta && cubierta.get(i)) {
				return false;
			}
		}
		return true;
	}

	private static List<String> palabrasDe(Tramo t) {
		return TextoDeDictado.palabras(TextoDeDictado.unidades(t.texto()));
	}

	/** Si el tramo es solo una etiqueta de seccion o una muletilla ("Antecedentes", "el paciente es"). */
	private static boolean esEtiqueta(Tramo t) {
		return palabrasDe(t).stream().allMatch(p -> ETIQUETAS.contains(p) || CONECTORES.contains(p) || RELLENO.contains(p));
	}

	/**
	 * Si es un verbo generico o un conector pegado a una cita aceptada de su misma frase ("Le colocaron una",
	 * "reconoce que" antes de la cita): lo dice la cita, no se pierde nada.
	 */
	private static boolean esVerboGenericoDeUnaCita(String dictado, List<TextoDeDictado.Unidad> unidades,
			BitSet cubierta, Tramo t) {
		if (t.texto().chars().anyMatch(Character::isDigit)
				|| palabrasDe(t).stream().anyMatch(MODIFICADORES::contains)) {
			return false;
		}
		for (int i = 0; i < unidades.size(); i++) {
			TextoDeDictado.Unidad u = unidades.get(i);
			if (u.inicio() >= t.fin()) {
				return cubierta.get(i) && dictado.substring(t.fin(), u.inicio()).isBlank();
			}
		}
		return false;
	}

	/** Suma al comienzo del tramo, si hace falta, hasta la palabra con contenido anterior de su misma frase. */
	private static Tramo conAnclaje(String dictado, List<TextoDeDictado.Unidad> unidades, BitSet cubierta,
			Tramo t) {
		int inicio = t.inicio();
		for (int i = unidades.size() - 1, pasos = 0; i >= 0 && pasos < 6; i--) {
			TextoDeDictado.Unidad u = unidades.get(i);
			if (u.fin() > t.inicio()) {
				continue;
			}
			pasos++;
			if (cubierta.get(i) || FIN_DE_FRASE.matcher(dictado.substring(u.fin(), inicio)).find()) {
				break;
			}
			inicio = u.inicio();
			if (contenidoReal(u.palabra())) {
				return new Tramo(inicio, t.fin(), dictado.substring(inicio, t.fin()));
			}
		}
		return t;
	}

	private static boolean esDebil(Tramo t) {
		return TextoDeDictado.unidades(t.texto()).stream().noneMatch(u -> contenidoReal(u.palabra()));
	}

	/** Si dos tramos estan en la misma frase y a lo sumo {@value #HUECO_MAXIMO} palabras uno del otro. */
	private static boolean vecinos(String dictado, List<TextoDeDictado.Unidad> unidades, BitSet cubierta, Tramo a,
			Tramo b) {
		if (FIN_DE_FRASE.matcher(dictado.substring(a.fin(), b.inicio())).find()
				|| !sinCitaEntre(unidades, cubierta, a.fin(), b.inicio())) {
			return false;
		}
		return unidades.stream().filter(u -> u.inicio() >= a.fin() && u.fin() <= b.inicio()).count() <= HUECO_MAXIMO;
	}

	private static boolean conContenido(String palabra) {
		return ControlDelDictado.esPalabraConContenido(palabra) && !RELLENO.contains(palabra);
	}

	private static boolean hayCorteEntre(String dictado, TextoDeDictado.Unidad a, TextoDeDictado.Unidad b) {
		return SEPARADOR.matcher(dictado.substring(a.fin(), b.inicio())).find();
	}

	/** Recorta los conectores de los bordes; si no queda una palabra con contenido, no hay tramo. */
	private static void agregarTramo(String dictado, List<TextoDeDictado.Unidad> corrida, List<Tramo> tramos) {
		int primera = 0;
		int ultima = corrida.size() - 1;
		while (primera <= ultima && CONECTORES.contains(corrida.get(primera).palabra())) {
			primera++;
		}
		while (ultima >= primera && CONECTORES.contains(corrida.get(ultima).palabra())) {
			ultima--;
		}
		if (primera > ultima) {
			return;
		}
		int inicio = corrida.get(primera).inicio();
		int fin = corrida.get(ultima).fin();
		tramos.add(new Tramo(inicio, fin, dictado.substring(inicio, fin)));
	}
}
