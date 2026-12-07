package com.akine.assistant.application;

import com.akine.assistant.spi.ResultadoDeHerramienta;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Períodos reconocibles sin interpretar la pregunta con el modelo. Extremos inclusivos. */
public record PeriodoDeLaPregunta(LocalDate desde, LocalDate hasta) {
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
	public static LocalDate vigencia(String aviso) {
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
	private String parcialDe(PeriodoDeLaPregunta pedido, List<String> avisos) {
		if (!desde.equals(pedido.desde) || !hasta.isBefore(pedido.hasta)) return null;
		for (String aviso : avisos) {
			Tope tope = tope(aviso);
			if (tope != null && tope.hasta().equals(hasta) && dias() == tope.dias()) {
				DateTimeFormatter forma = desde.getYear() == hasta.getYear() ? DIA_MES : DIA_MES_ANIO;
				return tope.que() + ": los datos cubren solo " + dias() + " de los " + pedido.dias()
						+ " días pedidos, del " + forma.format(desde) + " al " + forma.format(hasta)
						+ ". El resto del período no está incluido.";
			}
		}
		return null;
	}
	private static final DateTimeFormatter DIA_MES = DateTimeFormatter.ofPattern("dd/MM");
	private static final DateTimeFormatter DIA_MES_ANIO = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	/**
	 * Como lee la persona un aviso de vigencia o de tope: la fecha en dia/mes, igual que {@code {{rN.vigencia}}}.
	 * La forma con AAAA-MM-DD es el contrato con las herramientas y no cambia; los demas avisos vuelven tal cual.
	 */
	static String paraElUsuario(String aviso) {
		LocalDate fecha = vigencia(aviso);
		if (fecha != null) return "Datos vigentes al " + DIA_MES.format(fecha) + ".";
		Tope tope = tope(aviso);
		return tope == null ? aviso
				: tope.que() + " limitados a " + tope.dias() + " días, hasta el " + DIA_MES.format(tope.hasta()) + ".";
	}
	/**
	 * Que hacer con un resultado frente al periodo que pide la pregunta.
	 *
	 * @param consultado        el rango que consulto la herramienta, o {@code null} si no consulto ninguno
	 * @param descartaLasFilas  consulto un rango que no cubre lo pedido y no lo explica un tope: hay que reconsultar
	 * @param cubreLoPedido     el rango consultado contiene todo lo pedido
	 * @param limites           lo que el usuario tiene que leer sobre lo que quedo afuera
	 */
	public record Cobertura(PeriodoDeLaPregunta consultado, boolean descartaLasFilas, boolean cubreLoPedido,
			List<String> limites) { }

	/**
	 * El unico lugar que decide si las filas de un resultado se descartan por su periodo. Tres casos:
	 * <ol>
	 * <li>consulto un rango ("Periodo consultado", o las fechas de la entrada): tiene que cubrir lo pedido;</li>
	 * <li>informa un estado a una fecha ("Datos vigentes al"): no hay rango y no se descarta;</li>
	 * <li>cubrio una parte y declara su tope: no se descarta y el limite va a la respuesta.</li>
	 * </ol>
	 * Sin permiso o sin un periodo reconocido en la pregunta no se descarta nada.
	 */
	public static Cobertura cobertura(String pregunta, Map<String, Object> entrada, ResultadoDeHerramienta resultado,
			LocalDate hoy) {
		List<String> avisos = resultado.advertencias();
		PeriodoDeLaPregunta pedido = extraer(pregunta, hoy);
		PeriodoDeLaPregunta consultado = consultado(entrada, avisos, hoy);
		// Sin un periodo reconocido en la pregunta no se sabe cuanto falta: el tope va tal cual.
		if (pedido == null) return new Cobertura(consultado, false, false,
				avisos.stream().filter(a -> tope(a) != null).map(PeriodoDeLaPregunta::paraElUsuario).toList());
		if (resultado.sinPermiso() || consultado == null) return new Cobertura(consultado, false, false, List.of());
		if (consultado.cubre(pedido)) return new Cobertura(consultado, false, true, List.of());
		String parcial = consultado.parcialDe(pedido, avisos);
		return new Cobertura(consultado, parcial == null, false, parcial == null ? List.of() : List.of(parcial));
	}
	private long dias() { return ChronoUnit.DAYS.between(desde, hasta) + 1; }
	/** Si la fecha cae dentro de este periodo. */
	boolean incluye(LocalDate fecha) { return !fecha.isBefore(desde) && !fecha.isAfter(hasta); }
	String descripcion() { return "el período del " + desde + " al " + hasta; }
}
