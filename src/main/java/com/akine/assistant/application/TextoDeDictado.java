package com.akine.assistant.application;

import java.text.Normalizer;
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
	private static final String CENTENA = "cien|ciento|doscientos|trescientos|cuatrocientos";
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
	private static final Pattern NO_ALFANUMERICO = Pattern.compile("[^a-z0-9]+");
	private static final Pattern UN_SUELTO = Pattern.compile("\\b(?:un|uno|una)\\b");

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
			Map.entry("doscientos", 200), Map.entry("trescientos", 300), Map.entry("cuatrocientos", 400));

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
		return UN_METRO.matcher(sinUna).replaceAll("1");
	}

	static String sinTildes(String texto) {
		return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
	}

	/**
	 * Para comparar citas: cifras, sin tildes, solo letras y numeros separados por un espacio, y "un",
	 * "uno" y "una" como "1" (asi "mide uno ochenta" y "uno ochenta" dan lo mismo con o sin contexto).
	 */
	static String normalizar(String texto) {
		if (texto == null) {
			return "";
		}
		String plano = NO_ALFANUMERICO.matcher(sinTildes(conNumerosEnCifras(texto))).replaceAll(" ").strip();
		return UN_SUELTO.matcher(plano).replaceAll("1");
	}

	static List<String> palabras(String normal) {
		return normal.isEmpty() ? List.of() : List.of(normal.split(" "));
	}
}
