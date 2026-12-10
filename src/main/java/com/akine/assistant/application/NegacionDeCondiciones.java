package com.akine.assistant.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Las condiciones de la lista ({@link CatalogoDeLaFicha}) que el dictado niega: "no tiene hipertension",
 * "no es hipertenso", "niega diabetes", "no tiene diabetes ni asma", "sin marcapasos". La pantalla las
 * saca de la ficha, en vez de dejar la frase en observaciones.
 *
 * <p>Una condicion esta negada si antes de su nombre, en la misma frase, hay un negador y entre los dos
 * solo hay verbos de tener o ser ("tiene", "es", "padece"), articulos u otras condiciones de una lista
 * ("diabetes, hipertension ni asma"). "No camina bien y tiene diabetes" no niega la diabetes: "camina"
 * corta. "No, tiene diabetes" tampoco: la coma despues de algo que no es una condicion corta.
 *
 * <p>No niega nada una frase sobre un familiar ("el padre no es diabetico") ni una duda ("no se si tiene
 * presion alta", "creo que no es diabetico"): eso sigue en observaciones.
 */
final class NegacionDeCondiciones {

	/** Una condicion negada: su codigo y, en el texto analizado, desde el negador hasta el fin de su nombre. */
	record Negada(String codigo, int inicio, int fin) {
	}

	private static final Set<String> NEGADORES = Set.of("no", "niega", "nego", "sin", "nunca", "jamas", "ni",
			"tampoco", "ningun", "ninguna", "ninguno");

	/** Lo que puede haber entre el negador y la condicion sin cortar la negacion. */
	private static final Set<String> PUENTES = Set.of("tiene", "tenia", "tuvo", "ha", "habia", "es", "era", "fue",
			"esta", "estuvo", "padece", "padecio", "sufre", "sufrio", "presenta", "presento", "refiere", "hay",
			"antecedentes", "antecedente", "diagnostico", "diagnosticado", "diagnosticada", "diagnosticaron", "toma",
			"tomo", "usa", "lleva", "le", "se", "lo", "con", "tipo", "conocida", "conocido");

	/** Articulos y preposiciones: pueden ir entre un conector de lista y la condicion siguiente. */
	private static final Set<String> ARTICULOS = Set.of("la", "el", "los", "las", "1", "unos", "unas", "de", "del",
			"a", "al");

	/** Unen condiciones de una misma negacion: "no tiene diabetes y asma". */
	private static final Set<String> CONECTORES_DE_LISTA = Set.of("y", "e", "o", "u");

	private static final Set<String> FAMILIARES = Set.of("padre", "madre", "papa", "mama", "hijo", "hija", "hijos",
			"hijas", "tio", "tia", "tios", "tias", "primo", "prima", "esposo", "esposa", "marido", "pareja");
	private static final List<String> RAICES_DE_FAMILIARES = List.of("herman", "abuel", "familia", "sobrin");

	/** "No se si", "no se acuerda", "creo": una duda no es una negacion ("no se" solo, como en "no se opero", si). */
	private static final Pattern DUDA = Pattern.compile("\\b(?:no (?:se|sabe|sabemos|sabia) si|no (?:recuerda|recuerdo"
			+ "|me acuerdo|se acuerda|esta segur\\w*)|creo|cree|creemos|capaz|quizas?|tal vez|puede ser|duda\\w*"
			+ "|posiblemente|parece)\\b");
	private static final Pattern FIN_DE_FRASE = Pattern.compile("[.;!?\\n]");
	private static final Pattern CORTE_SUAVE = Pattern.compile("[,:]");
	/** Una raiz corta ("asma", "epoc") vale entera o seguida de "t" ("asmatico"): "epoca" no es EPOC. */
	private static final int RAIZ_CORTA = 5;

	private NegacionDeCondiciones() {
	}

	/** Si la frase habla de un familiar o es una duda: entonces no niega ninguna condicion del paciente. */
	static boolean noAplica(String frase) {
		List<String> palabras = TextoDeDictado.palabras(TextoDeDictado.unidades(frase));
		if (palabras.stream().anyMatch(p -> FAMILIARES.contains(p) || RAICES_DE_FAMILIARES.stream().anyMatch(p::startsWith))) {
			return true;
		}
		return DUDA.matcher(String.join(" ", palabras)).find();
	}

	/**
	 * Las condiciones negadas en un texto, en el orden en que se dicen y sin repetir.
	 *
	 * @param texto lo que se analiza (una cita o una frase del dictado); quien llama descarta antes, con
	 *              {@link #noAplica}, las frases de un familiar o de duda
	 */
	static List<Negada> en(String texto) {
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(texto);
		int n = unidades.size();
		String[] condicionEn = new String[n];
		int[] finDelNombre = new int[n];
		List<Integer> comienzos = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			if (condicionEn[i] != null) {
				continue;
			}
			for (Map.Entry<String, List<String>> condicion : CONDICIONES.entrySet()) {
				int largo = largoDelNombre(unidades, i, condicion.getValue());
				if (largo > 0) {
					for (int k = i; k < i + largo; k++) {
						condicionEn[k] = condicion.getKey();
					}
					finDelNombre[i] = i + largo - 1;
					comienzos.add(i);
					break;
				}
			}
		}
		Map<String, Negada> negadas = new LinkedHashMap<>();
		for (int comienzo : comienzos) {
			int negador = negador(texto, unidades, condicionEn, comienzo);
			if (negador >= 0) {
				negadas.putIfAbsent(condicionEn[comienzo], new Negada(condicionEn[comienzo],
						unidades.get(negador).inicio(), unidades.get(finDelNombre[comienzo]).fin()));
			}
		}
		return List.copyOf(negadas.values());
	}

	/** Negaciones seguidas de un texto ("no tiene diabetes, no tiene problemas del corazon"), con sus codigos. */
	record Grupo(int inicio, int fin, List<String> codigos) {
	}

	/**
	 * Las negaciones del texto juntas cuando entre una y otra no hay nada con contenido ni un fin de frase:
	 * cada grupo es una cita. Lo que hay entre dos grupos ("que lo aclaro porque se lo pregunto la medica")
	 * queda afuera, para que no se pierda.
	 */
	static List<Grupo> agrupar(String texto, List<Negada> negadas) {
		List<Negada> ordenadas = negadas.stream().sorted(java.util.Comparator.comparingInt(Negada::inicio)).toList();
		List<Grupo> grupos = new ArrayList<>();
		for (Negada n : ordenadas) {
			Grupo ultimo = grupos.isEmpty() ? null : grupos.get(grupos.size() - 1);
			if (ultimo != null && (n.inicio() <= ultimo.fin() || seguidas(texto.substring(ultimo.fin(), n.inicio())))) {
				List<String> codigos = new ArrayList<>(ultimo.codigos());
				codigos.add(n.codigo());
				grupos.set(grupos.size() - 1, new Grupo(ultimo.inicio(), Math.max(ultimo.fin(), n.fin()), codigos));
			}
			else {
				grupos.add(new Grupo(n.inicio(), n.fin(), List.of(n.codigo())));
			}
		}
		return grupos;
	}

	private static boolean seguidas(String entre) {
		return !FIN_DE_FRASE.matcher(entre).find() && !tieneContenido(entre);
	}

	/** Si una palabra sin la negacion tiene contenido: lo que queda de un tramo y no hay que perder. */
	static boolean tieneContenido(String texto) {
		return TextoDeDictado.palabras(TextoDeDictado.unidades(texto)).stream()
				.anyMatch(p -> ControlDelDictado.esPalabraConContenido(p) && !PUENTES.contains(p)
						&& !CoberturaDeLaFicha.RELLENO.contains(p) && !CoberturaDeLaFicha.CONECTORES.contains(p));
	}

	/** El indice del negador que alcanza a la condicion que empieza en {@code comienzo}, o -1. */
	private static int negador(String texto, List<TextoDeDictado.Unidad> unidades, String[] condicionEn, int comienzo) {
		boolean soloArticulos = true;
		for (int i = comienzo - 1; i >= 0; i--) {
			String entre = texto.substring(unidades.get(i).fin(), unidades.get(i + 1).inicio());
			if (FIN_DE_FRASE.matcher(entre).find() || (CORTE_SUAVE.matcher(entre).find() && condicionEn[i] == null)) {
				return -1;
			}
			String palabra = unidades.get(i).palabra();
			if (NEGADORES.contains(palabra)) {
				return i;
			}
			if (condicionEn[i] != null) {
				soloArticulos = true;
			}
			else if (CONECTORES_DE_LISTA.contains(palabra)) {
				if (!soloArticulos || i == 0 || condicionEn[i - 1] == null) {
					return -1;
				}
			}
			else if (PUENTES.contains(palabra)) {
				soloArticulos = false;
			}
			else if (!ARTICULOS.contains(palabra)) {
				return -1;
			}
		}
		return -1;
	}

	/** Cuantas unidades ocupa, desde {@code i}, alguna de las raices de la condicion; 0 si ninguna empieza ahi. */
	private static int largoDelNombre(List<TextoDeDictado.Unidad> unidades, int i, List<String> raices) {
		for (String raiz : raices) {
			String[] partes = raiz.split(" ");
			if (i + partes.length > unidades.size()) {
				continue;
			}
			boolean casa = true;
			for (int k = 0; k < partes.length && casa; k++) {
				String palabra = unidades.get(i + k).palabra();
				casa = k < partes.length - 1 ? palabra.equals(partes[k]) : empiezaCon(palabra, partes[k]);
			}
			if (casa) {
				return partes.length;
			}
		}
		return 0;
	}

	private static boolean empiezaCon(String palabra, String raiz) {
		return raiz.length() < RAIZ_CORTA ? palabra.equals(raiz) || palabra.startsWith(raiz + "t")
				: palabra.startsWith(raiz);
	}

	/** Las condiciones con codigo y las tipicas, cada una con las raices que la nombran. */
	private static final Map<String, List<String>> CONDICIONES;

	static {
		Map<String, List<String>> todas = new LinkedHashMap<>();
		for (String codigo : CatalogoDeLaFicha.CONDICIONES_CON_CODIGO) {
			todas.put(codigo, CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.getOrDefault(codigo, List.of()));
		}
		for (String tipica : CatalogoDeLaFicha.CONDICIONES_TIPICAS) {
			todas.put(tipica, CatalogoDeLaFicha.RAICES_DE_TIPICAS.getOrDefault(tipica, List.of()));
		}
		CONDICIONES = java.util.Collections.unmodifiableMap(todas);
	}
}
