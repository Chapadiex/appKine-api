package com.akine.assistant.application;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Importes expresados por el usuario, sin consultar resultados del modelo ni de herramientas. */
final class MontosDeLaPregunta {
	private static final Map<String, Integer> NUMEROS = Map.ofEntries(
			Map.entry("un", 1), Map.entry("uno", 1), Map.entry("una", 1), Map.entry("dos", 2),
			Map.entry("tres", 3), Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6),
			Map.entry("siete", 7), Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10),
			Map.entry("once", 11), Map.entry("doce", 12), Map.entry("trece", 13), Map.entry("catorce", 14),
			Map.entry("quince", 15), Map.entry("dieciseis", 16), Map.entry("diecisiete", 17),
			Map.entry("dieciocho", 18), Map.entry("diecinueve", 19), Map.entry("veinte", 20),
			Map.entry("veintiuno", 21), Map.entry("veintiun", 21), Map.entry("veintidos", 22),
			Map.entry("veintitres", 23), Map.entry("veinticuatro", 24), Map.entry("veinticinco", 25),
			Map.entry("veintiseis", 26), Map.entry("veintisiete", 27), Map.entry("veintiocho", 28),
			Map.entry("veintinueve", 29), Map.entry("treinta", 30), Map.entry("cuarenta", 40),
			Map.entry("cincuenta", 50), Map.entry("sesenta", 60), Map.entry("setenta", 70),
			Map.entry("ochenta", 80), Map.entry("noventa", 90), Map.entry("cien", 100),
			Map.entry("ciento", 100), Map.entry("doscientos", 200), Map.entry("trescientos", 300),
			Map.entry("cuatrocientos", 400), Map.entry("quinientos", 500), Map.entry("seiscientos", 600),
			Map.entry("setecientos", 700), Map.entry("ochocientos", 800), Map.entry("novecientos", 900));
	private static final String PALABRAS = String.join("|", NUMEROS.keySet()) + "|mil|millon|millones|luca|lucas|k|y";
	private static final Pattern EXPRESION = Pattern.compile("(?<![\\p{L}\\d])(?:\\d[\\d.,]*|(?:" + PALABRAS
			+ "))(?:\\s+(?:\\d[\\d.,]*|" + PALABRAS + "))*(?![\\p{L}\\d])");

	static List<BigDecimal> extraer(String texto) {
		String normalizado = Normalizer.normalize(texto == null ? "" : texto.toLowerCase(Locale.ROOT),
				Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		normalizado = normalizado.replaceAll("(?<=\\d)(?=k\\b)", " ");
		List<BigDecimal> montos = new ArrayList<>();
		Matcher matcher = EXPRESION.matcher(normalizado);
		while (matcher.find()) {
			BigDecimal total = BigDecimal.ZERO, parcial = BigDecimal.ZERO;
			boolean numero = false;
			for (String palabra : matcher.group().split("\\s+")) {
				if (palabra.equals("y")) continue;
				// "luca"/"lucas"/"k" valen mil solo detrás de una cantidad ("15 lucas", "una luca"): solas son
				// otra cosa (Lucas es un nombre) y no pueden contar como un monto que dijo el usuario.
				boolean coloquial = palabra.equals("k") || palabra.startsWith("luca");
				if (coloquial && parcial.signum() == 0) continue;
				if (palabra.equals("mil") || coloquial || palabra.startsWith("millon")) {
					BigDecimal factor = BigDecimal.valueOf(palabra.startsWith("millon") ? 1000000 : 1000);
					if (parcial.signum() == 0) parcial = BigDecimal.ONE;
					if (factor.intValue() == 1000000) { total = total.add(parcial).multiply(factor); }
					else { total = total.add(parcial.multiply(factor)); }
					parcial = BigDecimal.ZERO;
					numero = true;
				} else if (NUMEROS.containsKey(palabra)) {
					parcial = parcial.add(BigDecimal.valueOf(NUMEROS.get(palabra)));
					numero = true;
				} else {
					try {
						String cifra = palabra.replaceAll("[.,]+$", "").replace(".", "").replace(',', '.');
						parcial = parcial.add(new BigDecimal(cifra));
						numero = true;
					} catch (NumberFormatException ignored) { /* no es un importe */ }
				}
			}
			if (numero) montos.add(total.add(parcial));
		}
		return montos;
	}

	static boolean permitido(Map<String, Object> entrada, String pregunta, List<TurnoPrevio> historial) {
		Object monto = entrada.get("monto");
		if (monto == null && !"PAGO".equalsIgnoreCase(String.valueOf(entrada.get("tipo")))) return true;
		if (monto == null) return false;
		try {
			BigDecimal pedido = new BigDecimal(monto.toString());
			List<BigDecimal> dichos = extraer(pregunta);
			if (dichos.isEmpty() && pregunta != null && pregunta.strip().matches("(?iu)^(si|sí|dale|correcto|confirmo)[.!? ]*$")
					&& historial != null && !historial.isEmpty()) {
				dichos = extraer(historial.getLast().pregunta());
			}
			return dichos.stream().anyMatch(n -> n.compareTo(pedido) == 0);
		} catch (NumberFormatException e) { return false; }
	}
}
