package com.akine.assistant.application;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normaliza un dictado para compararlo: minusculas, sin tildes, sin puntuacion y con los numeros en
 * palabras pasados a cifras. Es el port de {@code conNumerosEnCifras} del front
 * ({@code dictado-de-ficha.ts}), con los mismos casos, porque Whisper escribe "setenta y dos" y el
 * modelo puede copiar "72" (o al reves): para el control es la misma cita.
 */
final class TextoDeDictado {

	private static final String UNIDAD = "uno|una|un|dos|tres|cuatro|cinco|seis|siete|ocho|nueve";
	private static final String ESPECIAL = "diez|once|doce|trece|catorce|quince|dieci(?:s[eé]is|siete|ocho|nueve)|veinte|"
			+ "veinti(?:uno|una|ún|un|d[oó]s|tr[eé]s|cuatro|cinco|s[eé]is|siete|ocho|nueve)";
	private static final String DECENA = "treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa";
	// El front llega hasta cuatrocientos; aca se suman los demas para los anios ("mil novecientos ochenta").
	private static final String CENTENA = "cien|ciento|doscientos|trescientos|cuatrocientos|quinientos|seiscientos|"
			+ "setecientos|ochocientos|novecientos";
	private static final String MENOR_QUE_CIEN =
			"(?:" + ESPECIAL + "|(?:" + DECENA + ")(?:\\s+y\\s+(?:" + UNIDAD + "))?|" + UNIDAD + ")";
	private static final Pattern NUMERO_EN_LETRAS = Pattern.compile(
			"(?<!\\p{L})(?:(?:" + CENTENA + ")(?:\\s+" + MENOR_QUE_CIEN + ")?|" + MENOR_QUE_CIEN + ")(?!\\p{L})",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern UNA_VEZ = Pattern.compile("(?<!\\p{L})una\\s+vez(?!\\p{L})",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern UN_METRO = Pattern.compile(
			"(?<=(?:altura|estatura|mide)(?!\\p{L})[^\\d]{0,12})(?<!\\p{L})(?:un|uno)(?=(?:\\s+metros?)?\\s+(?:con\\s+)?\\d)",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern PALABRA = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+");
	/** "2 mil 15" (dos mil quince) o "mil 980" (mil novecientos ochenta): los anios dichos en letras. */
	private static final Pattern MIL = Pattern.compile(
			"(?<![\\p{L}\\d])(?:(\\d{1,3})\\s+)?mil(?!\\p{L})(?:\\s+(\\d{1,3})(?!\\d))?",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private static final Map<String, Integer> VALOR_DE_PALABRA = Map.ofEntries(
			Map.entry("uno", 1), Map.entry("una", 1), Map.entry("un", 1), Map.entry("dos", 2), Map.entry("tres", 3),
			Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6), Map.entry("siete", 7),
			Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10), Map.entry("once", 11),
			Map.entry("doce", 12), Map.entry("trece", 13), Map.entry("catorce", 14), Map.entry("quince", 15),
			Map.entry("dieciseis", 16), Map.entry("diecisiete", 17), Map.entry("dieciocho", 18),
			Map.entry("diecinueve", 19), Map.entry("veinte", 20), Map.entry("veintiuno", 21),
			Map.entry("veintiuna", 21), Map.entry("veintiun", 21), Map.entry("veintidos", 22),
			Map.entry("veintitres", 23), Map.entry("veinticuatro", 24), Map.entry("veinticinco", 25),
			Map.entry("veintiseis", 26), Map.entry("veintisiete", 27), Map.entry("veintiocho", 28),
			Map.entry("veintinueve", 29), Map.entry("treinta", 30), Map.entry("cuarenta", 40),
			Map.entry("cincuenta", 50), Map.entry("sesenta", 60), Map.entry("setenta", 70),
			Map.entry("ochenta", 80), Map.entry("noventa", 90), Map.entry("cien", 100), Map.entry("ciento", 100),
			Map.entry("doscientos", 200), Map.entry("trescientos", 300), Map.entry("cuatrocientos", 400),
			Map.entry("quinientos", 500), Map.entry("seiscientos", 600), Map.entry("setecientos", 700),
			Map.entry("ochocientos", 800), Map.entry("novecientos", 900));

	private TextoDeDictado() {
	}

	/**
	 * Pasa a cifras los numeros chicos en letras ("pesa setenta y dos kilos" es "pesa 72 kilos"). Un
	 * "un" o "una" suelto queda como esta ("tiene una hernia"), salvo en "una vez" y en la altura.
	 */
	static String conNumerosEnCifras(String texto) {
		Matcher m = NUMERO_EN_LETRAS.matcher(texto);
		StringBuilder convertido = new StringBuilder();
		while (m.find()) {
			String hallado = m.group();
			String[] palabras = Arrays.stream(sinTildes(hallado).split("\\s+")).filter(p -> !p.equals("y"))
					.toArray(String[]::new);
			boolean suelto = palabras.length == 1 && palabras[0].matches("un|una|uno");
			int suma = 0;
			for (String p : palabras) {
				suma += VALOR_DE_PALABRA.getOrDefault(p, 0);
			}
			m.appendReplacement(convertido, Matcher.quoteReplacement(suelto ? hallado : String.valueOf(suma)));
		}
		m.appendTail(convertido);
		String sinUna = UNA_VEZ.matcher(convertido).replaceAll("1 vez");
		return conMiles(UN_METRO.matcher(sinUna).replaceAll("1"));
	}

	static String sinTildes(String texto) {
		return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
	}

	/** "2 mil 15" es 2015; "mil 980" es 1980; "mil" solo es 1000. */
	private static String conMiles(String texto) {
		Matcher m = MIL.matcher(texto);
		StringBuilder armado = new StringBuilder();
		while (m.find()) {
			int miles = m.group(1) == null ? 1 : Integer.parseInt(m.group(1));
			int resto = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
			m.appendReplacement(armado, String.valueOf(miles * 1000 + resto));
		}
		m.appendTail(armado);
		return armado.toString();
	}

	/**
	 * Una palabra del dictado, o un numero dicho en letras ("setenta y dos", "dos mil quince"), con el
	 * tramo del texto original que ocupa y su forma normalizada. Los items de la ficha se ubican en el
	 * dictado por estas unidades y la cobertura devuelve el texto original entre sus bordes.
	 */
	record Unidad(int inicio, int fin, String palabra) {
	}

	/**
	 * Las unidades del texto, ya normalizadas: sin tildes, en minusculas, con los numeros en letras
	 * como una cifra y "un", "uno" y "una" como "1". Es la cuenta de {@link #conNumerosEnCifras} y de
	 * {@link #normalizar}, pero sabiendo donde esta cada cosa.
	 */
	static List<Unidad> unidades(String texto) {
		List<Unidad> unidades = new ArrayList<>();
		if (texto == null) {
			return unidades;
		}
		Matcher numeros = NUMERO_EN_LETRAS.matcher(texto);
		int numeroDesde = -1;
		int numeroHasta = -1;
		String numeroValor = null;
		boolean hayNumero = numeros.find();
		Matcher palabras = PALABRA.matcher(texto);
		while (palabras.find()) {
			int inicio = palabras.start();
			while (hayNumero && numeros.end() <= inicio) {
				hayNumero = numeros.find();
			}
			if (hayNumero && numeros.start() <= inicio && inicio < numeros.end()) {
				if (numeroDesde != numeros.start()) {
					numeroDesde = numeros.start();
					numeroHasta = numeros.end();
					numeroValor = valorEnCifras(numeros.group());
					if (numeroValor != null) {
						unidades.add(new Unidad(numeroDesde, numeroHasta, numeroValor));
					}
				}
				if (numeroValor != null) {
					continue;
				}
			}
			String palabra = sinTildes(palabras.group()).replaceAll("[^a-z0-9]", "");
			if (palabra.isEmpty()) {
				continue;
			}
			unidades.add(new Unidad(inicio, palabras.end(), palabra.matches("un|uno|una") ? "1" : palabra));
		}
		return conMilesPorUnidad(unidades);
	}

	/** La cifra de un numero en letras, o {@code null} si es un "un", "uno" o "una" suelto. */
	private static String valorEnCifras(String hallado) {
		String[] palabras = Arrays.stream(sinTildes(hallado).split("\\s+")).filter(p -> !p.equals("y"))
				.toArray(String[]::new);
		if (palabras.length == 1 && palabras[0].matches("un|una|uno")) {
			return null;
		}
		int suma = 0;
		for (String p : palabras) {
			suma += VALOR_DE_PALABRA.getOrDefault(p, 0);
		}
		return String.valueOf(suma);
	}

	private static boolean esCifra(String palabra, int maximoDeCifras) {
		return palabra.length() <= maximoDeCifras && palabra.chars().allMatch(Character::isDigit);
	}

	/** Une "2", "mil" y "15" en la unidad "2015", con el tramo que ocupan los tres. */
	private static List<Unidad> conMilesPorUnidad(List<Unidad> unidades) {
		List<Unidad> unidos = new ArrayList<>();
		for (int i = 0; i < unidades.size(); i++) {
			Unidad u = unidades.get(i);
			if (!u.palabra().equals("mil")) {
				unidos.add(u);
				continue;
			}
			int inicio = u.inicio();
			int miles = 1;
			if (!unidos.isEmpty() && esCifra(unidos.get(unidos.size() - 1).palabra(), 3)) {
				Unidad anterior = unidos.remove(unidos.size() - 1);
				inicio = anterior.inicio();
				miles = Integer.parseInt(anterior.palabra());
			}
			int fin = u.fin();
			int resto = 0;
			if (i + 1 < unidades.size() && esCifra(unidades.get(i + 1).palabra(), 3)) {
				resto = Integer.parseInt(unidades.get(i + 1).palabra());
				fin = unidades.get(i + 1).fin();
				i++;
			}
			unidos.add(new Unidad(inicio, fin, String.valueOf(miles * 1000 + resto)));
		}
		return unidos;
	}

	/** Para comparar citas: las palabras de {@link #unidades} separadas por un espacio. */
	static String normalizar(String texto) {
		return String.join(" ", palabras(unidades(texto)));
	}

	static List<String> palabras(List<Unidad> unidades) {
		return unidades.stream().map(Unidad::palabra).toList();
	}

	static List<String> palabras(String normal) {
		return normal.isEmpty() ? List.of() : List.of(normal.split(" "));
	}
}
