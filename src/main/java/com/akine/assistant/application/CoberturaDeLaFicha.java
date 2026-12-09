package com.akine.assistant.application;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lo que el dictado dijo y ninguna cita aceptada cubre, para sumarlo a observaciones sin perderlo.
 *
 * <p>Dos pasos, de lo grueso a lo fino:
 * <ol>
 * <li>Las <b>frases</b> sin cubrir, como en la evaluacion ({@link ControlDelDictado#sinUbicar}): se
 * devuelven enteras.</li>
 * <li>En las demas frases, cada <b>corrida de palabras</b> con contenido que ninguna cita cubre
 * ("pesa setenta y dos kilos y medio" cuando el peso no se acepto). El tramo va tal cual se dijo,
 * desde la primera palabra sin cubrir hasta la ultima, sin pasar del separador ni de la cita siguiente,
 * y sin partir palabras.</li>
 * </ol>
 *
 * <p>Una palabra esta cubierta si cae dentro de una cita aceptada o si es una palabra con contenido que
 * alguna cita ya dijo (la misma regla permisiva de {@link ControlDelDictado}). Los conectores y las
 * muletillas ("y", "o sea", "eh", "bueno") no hacen una observacion por si solos y se recortan de los
 * bordes de cada tramo.
 */
final class CoberturaDeLaFicha {

	private static final Pattern SEPARADOR = Pattern.compile("[.;:,\\n]");

	/** Relleno del habla: no cuenta como contenido aunque tenga cuatro letras o mas. */
	private static final Set<String> RELLENO = Set.of("bueno", "sea", "dale", "ehh", "mmm", "ajá", "aja",
			"menos", "reconoce", "reconocio", "aclara", "indica", "manifiesta");

	/** Hasta cuantas palabras puede haber entre dos tramos para pegarlos: mas seria repetir lo ya cargado. */
	private static final int HUECO_MAXIMO = 4;
	private static final Pattern FIN_DE_FRASE = Pattern.compile("[.;!?\\n]");

	/** Se recortan del inicio y del final de un tramo. */
	private static final Set<String> CONECTORES = Set.of("y", "e", "o", "u", "ni", "pero", "eh", "ehh", "em", "mm",
			"mmm", "este", "bueno", "sea", "entonces", "tambien", "ademas");

	private CoberturaDeLaFicha() {
	}

	private record Tramo(int inicio, int fin, String texto) {
	}

	/**
	 * @param cubiertas palabras ({@link ControlDelDictado#palabras}) de las citas aceptadas
	 * @param rangos {@code [inicio, fin)} de cada cita aceptada, en unidades de {@link TextoDeDictado#unidades}
	 * @return los tramos del dictado, tal como se dijeron, en el orden en que se dijeron
	 */
	static List<String> sinUbicar(String dictado, Set<String> cubiertas, List<int[]> rangos) {
		List<Tramo> tramos = new ArrayList<>();
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);

		// 1. Las frases sin cubrir, enteras. Sus unidades no se vuelven a mirar.
		BitSet enFrases = new BitSet(unidades.size());
		int desde = 0;
		for (String frase : ControlDelDictado.sinUbicar(dictado, cubiertas)) {
			int inicio = dictado.indexOf(frase, desde);
			if (inicio < 0) {
				continue;
			}
			desde = inicio + frase.length();
			// "Bueno" o "eh" solos no son un dato: no hacen una observacion.
			if (TextoDeDictado.unidades(frase).stream().noneMatch(u -> conContenido(u.palabra()))) {
				continue;
			}
			tramos.add(new Tramo(inicio, desde, frase));
			for (int i = 0; i < unidades.size(); i++) {
				if (unidades.get(i).inicio() >= inicio && unidades.get(i).fin() <= desde) {
					enFrases.set(i);
				}
			}
		}

		// 2. Las corridas de palabras sin cubrir de las otras frases.
		BitSet cubierta = new BitSet(unidades.size());
		for (int[] rango : rangos) {
			cubierta.set(rango[0], rango[1]);
		}
		int i = 0;
		while (i < unidades.size()) {
			if (cubierta.get(i) || enFrases.get(i) || cubiertaPorPalabra(unidades.get(i), cubiertas)) {
				i++;
				continue;
			}
			int fin = i;
			while (fin + 1 < unidades.size() && !cubierta.get(fin + 1) && !enFrases.get(fin + 1)
					&& !cubiertaPorPalabra(unidades.get(fin + 1), cubiertas)
					&& !hayCorteEntre(dictado, unidades.get(fin), unidades.get(fin + 1))) {
				fin++;
			}
			agregarTramo(dictado, unidades.subList(i, fin + 1), tramos);
			i = fin + 1;
		}
		tramos.sort(java.util.Comparator.comparingInt(Tramo::inicio));
		return pegarLosDebiles(dictado, unidades, tramos).stream().map(Tramo::texto).toList();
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
			List<Tramo> tramos) {
		List<Tramo> resultado = new ArrayList<>();
		for (int i = 0; i < tramos.size(); i++) {
			Tramo t = tramos.get(i);
			if (esDebil(t)) {
				Tramo anterior = resultado.isEmpty() ? null : resultado.get(resultado.size() - 1);
				Tramo siguiente = i + 1 < tramos.size() ? tramos.get(i + 1) : null;
				if (anterior != null && vecinos(dictado, unidades, anterior, t)) {
					resultado.set(resultado.size() - 1,
							new Tramo(anterior.inicio(), t.fin(), dictado.substring(anterior.inicio(), t.fin())));
					continue;
				}
				if (siguiente != null && vecinos(dictado, unidades, t, siguiente)) {
					tramos.set(i + 1, new Tramo(t.inicio(), siguiente.fin(), dictado.substring(t.inicio(), siguiente.fin())));
					continue;
				}
				if (t.texto().chars().noneMatch(Character::isDigit)) {
					continue;
				}
			}
			resultado.add(t);
		}
		return resultado;
	}

	private static boolean esDebil(Tramo t) {
		return TextoDeDictado.unidades(t.texto()).stream().noneMatch(u -> contenidoReal(u.palabra()));
	}

	/** Si dos tramos estan en la misma frase y a lo sumo {@value #HUECO_MAXIMO} palabras uno del otro. */
	private static boolean vecinos(String dictado, List<TextoDeDictado.Unidad> unidades, Tramo a, Tramo b) {
		if (FIN_DE_FRASE.matcher(dictado.substring(a.fin(), b.inicio())).find()) {
			return false;
		}
		return unidades.stream().filter(u -> u.inicio() >= a.fin() && u.fin() <= b.inicio()).count() <= HUECO_MAXIMO;
	}

	private static boolean cubiertaPorPalabra(TextoDeDictado.Unidad unidad, Set<String> cubiertas) {
		return conContenido(unidad.palabra()) && ControlDelDictado.cubierta(unidad.palabra(), cubiertas);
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
		if (primera > ultima || corrida.subList(primera, ultima + 1).stream()
				.noneMatch(u -> conContenido(u.palabra()))) {
			return;
		}
		int inicio = corrida.get(primera).inicio();
		int fin = corrida.get(ultima).fin();
		tramos.add(new Tramo(inicio, fin, dictado.substring(inicio, fin)));
	}
}
