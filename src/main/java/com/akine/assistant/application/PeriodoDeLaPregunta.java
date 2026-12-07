package com.akine.assistant.application;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Períodos reconocibles sin interpretar la pregunta con el modelo. Extremos inclusivos. */
record PeriodoDeLaPregunta(LocalDate desde, LocalDate hasta) {
	private static final List<String> MESES = List.of("enero", "febrero", "marzo", "abril", "mayo", "junio",
			"julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre");
	private static final List<String> DIAS = List.of("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo");
	private static final Pattern FECHA = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");

	static PeriodoDeLaPregunta extraer(String pregunta, LocalDate hoy) {
		if (pregunta == null || hoy == null) return null;
		String p = Normalizer.normalize(pregunta, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
		if (p.matches(".*\\bmes pasado\\b.*")) return mes(YearMonth.from(hoy).minusMonths(1));
		if (p.matches(".*\\b(este mes|mes actual)\\b.*")) return mes(YearMonth.from(hoy));
		LocalDate lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		if (p.matches(".*\\b(la |esta )?semana pasada\\b.*")) return new PeriodoDeLaPregunta(lunes.minusWeeks(1), lunes.minusDays(1));
		if (p.matches(".*\\besta semana\\b.*")) return new PeriodoDeLaPregunta(lunes, lunes.plusDays(6));
		Matcher m = Pattern.compile("\\b(?:en )?los ultimos (\\d{1,4}) dias\\b").matcher(p);
		if (m.find()) { int n = Integer.parseInt(m.group(1)); return n < 1 ? null : new PeriodoDeLaPregunta(hoy.minusDays(n - 1L), hoy); }
		if (p.matches(".*\\bhoy\\b.*")) return dia(hoy);
		if (p.matches(".*\\bayer\\b.*")) return dia(hoy.minusDays(1));
		if (p.matches(".*\\bmanana\\b.*")) return dia(hoy.plusDays(1));
		m = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\b").matcher(p);
		if (m.find()) return fecha(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3), hoy);
		m = Pattern.compile("\\b(\\d{1,2}) de (" + String.join("|", MESES) + ")(?: de (\\d{4}))?\\b").matcher(p);
		if (m.find()) return fecha(Integer.parseInt(m.group(1)), MESES.indexOf(m.group(2)) + 1, m.group(3), hoy);
		m = Pattern.compile("\\b(?:el |el proximo |proximo )(lunes|martes|miercoles|jueves|viernes|sabado|domingo)\\b").matcher(p);
		if (m.find()) {
			DayOfWeek d = DayOfWeek.of(DIAS.indexOf(m.group(1)) + 1);
			boolean pasado = p.matches(".*\\b(pasado|pasada|fue|fueron|hubo|vino|vinieron|aplico|aplicaron|atendio|atendieron|paso|hizo|hicieron)\\b.*");
			return dia(hoy.with(!m.group().contains("proximo") && pasado
					? TemporalAdjusters.previous(d) : TemporalAdjusters.next(d)));
		}
		return null;
	}

	private static PeriodoDeLaPregunta fecha(int dia, int mes, String anio, LocalDate hoy) {
		try { return dia(LocalDate.of(anio == null ? hoy.getYear() : Integer.parseInt(anio), mes, dia)); }
		catch (java.time.DateTimeException e) { return null; }
	}
	private static PeriodoDeLaPregunta dia(LocalDate fecha) { return new PeriodoDeLaPregunta(fecha, fecha); }
	private static PeriodoDeLaPregunta mes(YearMonth mes) { return new PeriodoDeLaPregunta(mes.atDay(1), mes.atEndOfMonth()); }
	boolean cubre(PeriodoDeLaPregunta pedido) { return !desde.isAfter(pedido.desde) && !hasta.isBefore(pedido.hasta); }

	static PeriodoDeLaPregunta consultado(Map<String, Object> entrada, List<String> avisos, LocalDate hoy) {
		for (String aviso : avisos) {
			PeriodoDeLaPregunta delAviso = delAviso(aviso);
			if (delAviso != null) return delAviso;
		}
		// Un estado a una fecha no es un rango que se pueda ampliar: tampoco se deduce de la entrada.
		if (avisos.stream().anyMatch(a -> vigencia(a) != null)) return null;
		try {
			Object fecha = entrada.get("fecha");
			if (fecha != null) {
				PeriodoDeLaPregunta relativo = extraer(fecha.toString(), hoy);
				return relativo != null ? relativo : dia(LocalDate.parse(fecha.toString()));
			}
			Object desde = entrada.getOrDefault("desde", entrada.get("fecha_desde"));
			Object hasta = entrada.getOrDefault("hasta", entrada.get("fecha_hasta"));
			if (desde != null && hasta != null) return new PeriodoDeLaPregunta(LocalDate.parse(desde.toString()), LocalDate.parse(hasta.toString()));
		} catch (java.time.DateTimeException ignored) { /* No se puede verificar el período. */ }
		return null;
	}
	/**
	 * El periodo que declara una advertencia de herramienta, o {@code null} si no declara ninguno. Admite texto
	 * entre "consultado:" y las fechas ("últimos 30 días, del ... al ...").
	 */
	static PeriodoDeLaPregunta delAviso(String aviso) {
		if (!aviso.startsWith("Período consultado:")) return null;
		Matcher m = FECHA.matcher(aviso);
		if (!m.find()) return null;
		LocalDate desde = LocalDate.parse(m.group(1));
		return m.find() ? new PeriodoDeLaPregunta(desde, LocalDate.parse(m.group(1))) : null;
	}
	private static final Pattern VIGENCIA = Pattern.compile("Datos vigentes al (\\d{4}-\\d{2}-\\d{2})\\.");
	/**
	 * La fecha de "Datos vigentes al AAAA-MM-DD.", o {@code null}. Es la forma de las herramientas que informan un
	 * estado a una fecha, frente a "Período consultado", de las que consultan un rango.
	 */
	static LocalDate vigencia(String aviso) {
		Matcher m = VIGENCIA.matcher(aviso);
		return m.matches() ? LocalDate.parse(m.group(1)) : null;
	}
	private static final Pattern TOPE = Pattern.compile(
			"(.+) limitad[oa]s a (\\d{1,4}) días, hasta el (\\d{4}-\\d{2}-\\d{2})\\.");
	/** "<Que> limitados a N días, hasta el AAAA-MM-DD.": la herramienta no puede leer mas de N dias por consulta. */
	record Tope(String que, int dias, LocalDate hasta) { }
	static Tope tope(String aviso) {
		Matcher m = TOPE.matcher(aviso);
		return m.matches() ? new Tope(m.group(1), Integer.parseInt(m.group(2)), LocalDate.parse(m.group(3))) : null;
	}
	/**
	 * Cobertura parcial declarada: este periodo consultado empieza donde empieza el pedido, no llega a su fin y la
	 * herramienta declara que ahi esta su tope. Volver a consultar no traeria mas, asi que no es un error. Un
	 * recorte que se arregla reconsultando (otro inicio, menos dias que el tope) no entra.
	 *
	 * @return lo que el usuario tiene que leer, o {@code null} si no es este caso
	 */
	String parcialDe(PeriodoDeLaPregunta pedido, List<String> avisos) {
		if (!desde.equals(pedido.desde) || !hasta.isBefore(pedido.hasta)) return null;
		for (String aviso : avisos) {
			Tope tope = tope(aviso);
			if (tope != null && tope.hasta().equals(hasta) && dias() == tope.dias())
				return tope.que() + ": los datos cubren solo " + dias() + " de los " + pedido.dias()
						+ " días pedidos, del " + desde + " al " + hasta + ". El resto del período no está incluido.";
		}
		return null;
	}
	private long dias() { return ChronoUnit.DAYS.between(desde, hasta) + 1; }
	/** Si la fecha cae dentro de este periodo. */
	boolean incluye(LocalDate fecha) { return !fecha.isBefore(desde) && !fecha.isAfter(hasta); }
	String descripcion() { return "el período del " + desde + " al " + hasta; }
}
