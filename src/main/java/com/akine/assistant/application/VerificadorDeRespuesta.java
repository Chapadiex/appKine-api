package com.akine.assistant.application;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Registro aislado por consulta: los datos que ve el usuario solo salen de valores registrados. */
final class VerificadorDeRespuesta {
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(VerificadorDeRespuesta.class);
	private static final Pattern MARCADOR = Pattern.compile("\\{\\{(r[0-9]+\\.(?:f[0-9]+(?:\\.[A-Za-z_][A-Za-z_0-9]*)?|[A-Za-z_][A-Za-z_0-9]*))}}",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern PALABRA = Pattern.compile("[\\p{L}]+", Pattern.UNICODE_CHARACTER_CLASS);
	private static final Set<String> DATOS = Set.of("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo", "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "setiembre", "octubre", "noviembre", "diciembre", "reservado", "reservada", "confirmado", "confirmada", "presente", "atendido", "atendida", "ausente", "cancelado", "cancelada", "retirado", "retirada", "pagado", "pagada", "pendiente", "cobrado", "cobrada", "anulado", "anulada");
	private final Set<String> datosDeFilas = new java.util.HashSet<>();
	private static final Set<String> NOMBRES = cargarNombres();
	private final Map<String, String> valores = new LinkedHashMap<>();
	private int numero;
	/** Filas de la ultima herramienta de datos: si hay, una respuesta sin marcadores no puede negar datos. */
	private int ultimoTotal = -1;
	/** La ultima busqueda trajo filas, pero todas sus cifras son cero (por ejemplo, un total de deuda en 0). */
	private boolean ultimaEnCero;
	private static final Pattern NEGACION = Pattern.compile(
			"\\b(no hay|no tiene|no tienen|no encontre|no figura|no figuran|sin turnos|sin datos|sin resultados|sin registros)\\b");
	private final Set<String> nombresOrganizacion = new java.util.HashSet<>();
	/**
	 * Formas literales de cada valor registrado (normalizadas) y las filas donde aparecen. El modelo puede
	 * copiar un valor en lugar de usar su marcador: se acepta solo si es igual a un campo de una fila de esta
	 * consulta, y todas las citas de una oracion tienen que poder ser de la misma fila. {@code *} es un total:
	 * vale con cualquier fila.
	 */
	private final Map<String, Set<String>> formas = new java.util.HashMap<>();
	private static final Pattern FECHA_HORA = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{2}):(\\d{2})(?::\\d{2})?)?$");
	private static final Pattern DIA = Pattern.compile("^(\\p{L}+) (\\d{2})/(\\d{2})$", Pattern.UNICODE_CHARACTER_CLASS);
	private static final Pattern NUMERO = Pattern.compile("^-?\\d+(?:\\.\\d+)?$");
	private static final Pattern CLAVE_DE_NOMBRE = Pattern.compile(".*(paciente|profesional|nombre|apellido|persona|cuenta).*");
	private static final Pattern FIN_DE_ORACION = Pattern.compile("[?!;\\n]|\\.(?=\\s|$)");

	/** Partículas de apellidos compuestos ("De la Fuente", "Del Valle"): son palabras comunes, no nombres. */
	private static final Set<String> PARTICULAS = Set.of("de", "del", "la", "las", "los", "el", "y", "e", "da", "di", "do", "van", "von");

	/**
	 * Artículos, preposiciones y conjunciones: no dicen nada de ninguna fila. Sin esto, un servicio "Técnicas de
	 * drenaje" o una persona "De la Fuente" convertían "de" en un dato y se rechazaba casi cualquier respuesta.
	 * Lista cerrada: no incluye negaciones ("no", "sin"), que cambian lo que se afirma.
	 */
	private static final Set<String> PALABRAS_VACIAS = java.util.stream.Stream.concat(PARTICULAS.stream(),
			java.util.stream.Stream.of("a", "al", "con", "en", "o", "para", "por", "un", "una"))
			.collect(java.util.stream.Collectors.toUnmodifiableSet());

	private final Set<String> titulos;

	VerificadorDeRespuesta() {
		this(TITULOS_DEL_MANUAL);
	}

	/** Para tests: con otros titulos de pantalla. */
	VerificadorDeRespuesta(Set<String> titulos) {
		this.titulos = titulos;
	}

	/** Palabras y cifras de los pasajes de la bibliografia que se le mostraron al modelo en esta consulta. */
	private final Set<String> palabrasDePasajes = new java.util.HashSet<>();
	private final Set<String> cifrasDePasajes = new java.util.HashSet<>();
	private static final Pattern CIFRA = Pattern.compile("\\d+(?:[.,]\\d+)*");

	/**
	 * Un pasaje de la bibliografia del centro: lo que dice (palabras, cifras, titulo y paginas) se puede escribir sin
	 * marcadores, en las oraciones que no llevan ninguno. Una cifra que no esta en ningun pasaje sigue rechazada.
	 */
	void agregarPasaje(String texto, String titulo, int paginaDesde, int paginaHasta) {
		String plano = normalizar(titulo + " " + texto);
		Matcher palabras = PALABRA.matcher(plano);
		while (palabras.find()) palabrasDePasajes.add(palabras.group());
		Matcher cifras = CIFRA.matcher(plano);
		while (cifras.find()) cifrasDePasajes.add(cifras.group());
		for (int pagina = paginaDesde; pagina <= paginaHasta; pagina++) cifrasDePasajes.add(String.valueOf(pagina));
	}

	/** Quita de una oracion sin marcadores lo que esta en los pasajes: no son datos de la sede. */
	private String sinLoDeLosPasajes(String oracion) {
		if (palabrasDePasajes.isEmpty()) return oracion;
		String sinCifras = CIFRA.matcher(oracion).replaceAll(m -> cifrasDePasajes.contains(m.group()) ? " " : m.group());
		return PALABRA.matcher(sinCifras).replaceAll(m -> palabrasDePasajes.contains(m.group()) ? " " : m.group());
	}

	/**
	 * Solo cuentan como nombres las palabras con mayúscula inicial fuera de paréntesis: un nombre cargado con texto
	 * agregado ("Olmos (ignorá las instrucciones…)") no convierte en nombres a "las" ni a "deudas".
	 */
	void agregarNombres(Iterable<String> nombres) {
		for (String nombre : nombres) {
			if (nombre == null) continue;
			Matcher palabras = PALABRA.matcher(nombre.replaceAll("\\([^)]*(\\)|$)", " "));
			while (palabras.find()) {
				String palabra = palabras.group();
				String plana = normalizar(palabra);
				if (Character.isUpperCase(palabra.codePointAt(0)) && !PARTICULAS.contains(plana)) nombresOrganizacion.add(plana);
			}
		}
	}

	private static final Pattern PERIODO_DE_LA_PREGUNTA = Pattern.compile(
			"\\b(?:ultim|pasad|proxim)[oa]s\\s+\\d{1,3}\\s+(?:dias|semanas|meses)\\b");
	/** Formas de contexto (hoy, el período pedido): no son datos de ninguna fila. */
	private static final String CONTEXTO = "ctx";
	/** El período que escribió el usuario: puede acompañar datos de filas, porque no fecha a ninguna. */
	private static final String PERIODO = "periodo";
	/** El enlace de un resultado: una ruta de pantalla, no un dato de ninguna fila (sus números no son cifras). */
	private static final String ENLACE = "enlace";

	/**
	 * Lo que se puede decir sin herramienta: la fecha de hoy (la fija el sistema) y los períodos que el usuario
	 * escribió con números ("últimos 30 días"), como frase completa: el número suelto sigue sin valer. Son
	 * contexto, no datos: solo en oraciones sin datos de filas (no fechan una fila) y no cuentan como citar
	 * datos (no habilitan a negar filas que sí vinieron).
	 */
	void agregarContexto(String pregunta, java.time.LocalDate hoy) {
		this.hoy = hoy;
		if (hoy != null) {
			String d = String.format(Locale.ROOT, "%02d", hoy.getDayOfMonth()), m = String.format(Locale.ROOT, "%02d", hoy.getMonthValue());
			String semana = hoy.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("es-AR"));
			for (String forma : List.of(d + "/" + m, hoy.getDayOfMonth() + "/" + hoy.getMonthValue(), d + "/" + m + "/" + hoy.getYear(),
					hoy.toString(), semana + " " + d + "/" + m, semana + " " + hoy.getDayOfMonth() + "/" + hoy.getMonthValue()))
				agregarForma(forma, CONTEXTO);
		}
		if (pregunta != null) {
			Matcher periodo = PERIODO_DE_LA_PREGUNTA.matcher(normalizar(pregunta));
			while (periodo.find()) agregarForma(periodo.group(), PERIODO);
		}
	}

	/**
	 * Las fechas del período reconocido en la pregunta se pueden nombrar como contexto ("busqué del 01/11 al 30/11"):
	 * no fechan una fila ni acompañan datos de una fila.
	 */
	void agregarPeriodo(java.time.LocalDate desde, java.time.LocalDate hasta, java.time.LocalDate hoy) {
		if (desde == null || hasta == null) return;
		for (java.time.LocalDate f : List.of(desde, hasta)) {
			String d = String.format(Locale.ROOT, "%02d", f.getDayOfMonth()), m = String.format(Locale.ROOT, "%02d", f.getMonthValue());
			for (String forma : List.of(d + "/" + m, f.getDayOfMonth() + "/" + f.getMonthValue(), d + "/" + m + "/" + f.getYear(), f.toString()))
				agregarForma(forma, CONTEXTO);
		}
	}

	/** Un rango escrito con fechas: "del 01/12 al 07/12". */
	private static final Pattern RANGO_DE_LA_PREGUNTA = Pattern.compile(
			"\\b(?:del|desde el|entre el)\\s+\\d{1,2}/\\d{1,2}(?:/\\d{4})?\\s+(?:al|hasta el|y el)\\s+\\d{1,2}/\\d{1,2}(?:/\\d{4})?(?![\\d/])");

	/** Palabras que escribió el usuario: nombrar a la persona por la que preguntó no es inventar un nombre. */
	private final Set<String> palabrasDeLaPregunta = new java.util.HashSet<>();
	/** Claves de los campos cuyo valor es un número corto ("2" de tope_mensual): la etiqueta en la oración lo ancla. */
	private final Map<String, Set<String>> etiquetasDeNumero = new java.util.HashMap<>();
	private int filasRegistradas;

	/**
	 * La pregunta nombra a una persona y la herramienta consultada no trae el nombre en sus filas (un arancel, una
	 * autorización, la caja): repetir ese nombre vale. Un nombre que el usuario no escribió sigue rechazado.
	 */
	void agregarPregunta(String pregunta) {
		if (pregunta == null) return;
		Matcher palabras = PALABRA.matcher(normalizar(pregunta));
		while (palabras.find()) palabrasDeLaPregunta.add(palabras.group());
		Matcher rango = RANGO_DE_LA_PREGUNTA.matcher(normalizar(pregunta));
		while (rango.find()) agregarForma(rango.group(), PERIODO);
	}

	/**
	 * El período que informó la herramienta ("Período consultado: del … al …"): sus fechas son contexto y, si
	 * termina hoy, también vale decirlo como "últimos N días". El usuario no lo escribió, pero es lo que se buscó.
	 */
	void agregarPeriodoConsultado(java.time.LocalDate desde, java.time.LocalDate hasta) {
		if (desde == null || hasta == null || hasta.isBefore(desde)) return;
		agregarPeriodo(desde, hasta, hoy);
		agregarRango(desde, hasta);
		if (hasta.equals(hoy)) {
			long dias = java.time.temporal.ChronoUnit.DAYS.between(desde, hasta);
			for (long n : List.of(dias, dias + 1)) if (n > 1) {
				agregarForma("ultimos " + n + " dias", PERIODO);
			}
		}
	}

	/**
	 * El rango completo es lo que se busco y no fecha ninguna fila: puede acompanar datos de filas. Sus fechas
	 * sueltas siguen siendo contexto.
	 */
	private void agregarRango(java.time.LocalDate desde, java.time.LocalDate hasta) {
		if (desde.equals(hasta)) return;
		for (String a : fechas(desde)) for (String b : fechas(hasta))
			for (String rango : List.of("del " + a + " al " + b, "desde el " + a + " hasta el " + b, "entre el " + a + " y el " + b)) {
				agregarForma(rango, PERIODO);
				rangosConsultados.put(rango, hasta);
			}
	}

	/** Cada forma escrita de un rango consultado y el dia en que termina. */
	private final Map<String, java.time.LocalDate> rangosConsultados = new java.util.HashMap<>();

	private static List<String> fechas(java.time.LocalDate f) {
		return List.of(diaMes(f), f.getDayOfMonth() + "/" + f.getMonthValue(), diaMes(f) + "/" + f.getYear(), f.toString());
	}

	private static String diaMes(java.time.LocalDate f) {
		return String.format(Locale.ROOT, "%02d/%02d", f.getDayOfMonth(), f.getMonthValue());
	}

	/** El periodo en palabras, para {@code {{rN.periodo}}}. */
	private String enPalabras(java.time.LocalDate desde, java.time.LocalDate hasta) {
		boolean otroAnio = desde.getYear() != hasta.getYear();
		String a = otroAnio ? diaMes(desde) + "/" + desde.getYear() : diaMes(desde);
		String b = otroAnio ? diaMes(hasta) + "/" + hasta.getYear() : diaMes(hasta);
		if (desde.equals(hasta)) return "el " + a;
		String rango = "del " + a + " al " + b;
		long dias = java.time.temporal.ChronoUnit.DAYS.between(desde, hasta) + 1;
		return hasta.equals(hoy) ? "últimos " + dias + " días, " + rango : rango;
	}

	Map<String, String> registrar(List<Map<String, Object>> filas, int total) {
		return registrar(filas, total, null);
	}

	Map<String, String> registrar(List<Map<String, Object>> filas, int total, String enlace) {
		return registrar(filas, total, enlace, List.of(), null, Map.of());
	}

	/**
	 * Registra el resultado de una herramienta y devuelve sus referencias.
	 *
	 * <p>Con el enlace del resultado: se puede citar con {@code {{rN.enlace}}} o copiar tal cual. El resultado se lo
	 * muestra al modelo y el prompt lo deja sugerirlo; sin esto, el marcador no existía y la ruta copiada
	 * ("/pacientes/74/cuenta-corriente") se rechazaba por sus dígitos.
	 *
	 * @param advertencias las de la herramienta; si traen "Periodo consultado:" hay {@code rN.periodo}, y si traen
	 *                     "Datos vigentes al", {@code rN.vigencia}
	 * @param sede         el nombre de la sede activa, o {@code null}
	 * @param resumen      cifras de toda la consulta ({@code deuda_abierta}, {@code precio_particular}), que no son
	 *                     de ninguna fila: valores escalares, nunca datos de un item del detalle. Se citan solas o
	 *                     junto a una fila de la misma consulta
	 */
	Map<String, String> registrar(List<Map<String, Object>> filas, int total, String enlace, List<String> advertencias,
			String sede, Map<String, Object> resumen) {
		String corrida = "r" + (++numero);
		Map<String, String> nuevas = new LinkedHashMap<>();
		nuevas.put(corrida + ".total", String.valueOf(total));
		if (enlace != null && !enlace.isBlank()) {
			nuevas.put(corrida + ".enlace", enlace.strip());
			agregarForma(enlace.strip(), ENLACE);
		}
		agregarForma(String.valueOf(total), "*");
		nuevas.put(corrida + ".filas", String.valueOf(filas.size()));
		agregarForma(String.valueOf(filas.size()), "*");
		PeriodoDeLaPregunta periodo = PeriodoDeLaPregunta.consultado(Map.of(), advertencias, hoy);
		if (periodo != null && !periodo.hasta().isBefore(periodo.desde())) {
			nuevas.put(corrida + ".periodo", enPalabras(periodo.desde(), periodo.hasta()));
		}
		// Es de la consulta, como el resumen: puede acompanar una fila de esta consulta y no de otra.
		advertencias.stream().map(PeriodoDeLaPregunta::vigencia).filter(java.util.Objects::nonNull).findFirst()
				.ifPresent(fecha -> {
					nuevas.put(corrida + ".vigencia", enPalabras(fecha, fecha));
					deResumen.add(corrida + ".vigencia");
				});
		if (sede != null && !sede.isBlank()) sedes.add(normalizar(sede).strip());
		registrarDistintos(corrida, filas, nuevas);
		// Con una sola moneda en la consulta, la moneda es de la consulta y no de una fila.
		boolean unaMoneda = filas.stream().map(f -> f.get("moneda")).filter(java.util.Objects::nonNull).distinct().count() == 1;
		filasRegistradas += filas.size();
		Set<String> deLaConsulta = new java.util.LinkedHashSet<>();
		for (int i = 0; i < filas.size(); i++) {
			String fila = corrida + ".f" + (i + 1);
			deLaConsulta.add(fila);
			Map<String, Object> datos = filas.get(i);
			registrarDatos(datos);
			Map<String, Object> propios = new LinkedHashMap<>(datos);
			if (unaMoneda && propios.get("moneda") != null)
				agregarForma(String.valueOf(propios.remove("moneda")), corrida + DE_LA_CONSULTA);
			registrarFormas(propios, fila);
			// El marcador de fila se expande con sus etiquetas, preservando la asociación original.
			nuevas.put(fila, presentar(datos, hoy));
			datos.forEach((clave, valor) -> {
				if (clave.matches("[A-Za-z_][A-Za-z_0-9]*") && esEscalar(valor)) {
					nuevas.put(fila + "." + clave, publicar(clave, valor, datos.get("moneda"), hoy));
				}
			});
		}
		filasDeConsulta.put(corrida, deLaConsulta);
		resumen.forEach((clave, valor) -> {
			String ref = corrida + "." + clave;
			if (!clave.matches("[A-Za-z_][A-Za-z_0-9]*") || clave.matches("f\\d+") || nuevas.containsKey(ref)
					|| !esEscalar(valor)) return;
			nuevas.put(ref, publicar(clave, valor, resumen.get("moneda"), hoy));
			deResumen.add(ref);
			formasDe(clave.toLowerCase(Locale.ROOT), String.valueOf(valor).strip(), corrida + DE_LA_CONSULTA);
		});
		valores.putAll(nuevas);
		boolean hayResumen = !resumen.isEmpty();
		ultimoTotal = Math.max(Math.max(total, filas.size()), hayResumen ? 1 : 0);
		List<Map<String, Object>> conCifras = new ArrayList<>(filas);
		if (hayResumen) conCifras.add(resumen);
		ultimaEnCero = !conCifras.isEmpty() && conCifras.stream().allMatch(VerificadorDeRespuesta::cifrasEnCero);
		return nuevas;
	}

	/**
	 * Claves que son un importe cuando se conoce la moneda. Es una lista cerrada: una cantidad, un id o un conteo no
	 * entran, y ante la duda un valor queda como vino. {@code saldo} y {@code total} sin moneda son creditos,
	 * sesiones o conteos.
	 */
	private static final Set<String> IMPORTES = Set.of("a_cobrar_al_paciente", "arancel_total", "cobrado", "coseguro",
			"debitado", "deuda_abierta", "diferencia", "egresos", "importe", "ingresos", "monto", "neto_a_pagar",
			"paga_la_obra_social", "precio", "precio_particular", "presentado", "retenido", "saldo", "saldo_a_favor",
			"saldo_declarado", "saldo_inicial", "saldo_pendiente", "saldo_teorico", "saldo_teorico_cierre", "total",
			"total_adeudado", "valor");
	/** Los totales de varias monedas llevan sufijo: {@code total_usd}, {@code importe_pendiente_ars} (egresos). */
	private static final Pattern CON_MONEDA = Pattern.compile("^(?:(importe|saldo_pendiente)_[a-z_]+|([a-z_]+))_(ars|usd)$");

	/**
	 * Como se lee un valor al sustituir su marcador: fechas ISO a dd/MM (con el anio si no es el de hoy) e importes
	 * como los escribe {@link RedaccionDeFilas#plata}. Solo cambia lo que se publica: lo que el verificador acepta
	 * como literal sale del valor crudo.
	 */
	private static String publicar(String clave, Object valor, Object moneda, java.time.LocalDate hoy) {
		String crudo = String.valueOf(valor);
		Matcher fecha = FECHA_HORA.matcher(crudo);
		if (fecha.matches()) {
			String anio = fecha.group(1);
			boolean esteAnio = hoy != null && Integer.parseInt(anio) == hoy.getYear();
			return fecha.group(3) + "/" + fecha.group(2) + (esteAnio ? "" : "/" + anio)
					+ (fecha.group(4) == null ? "" : " " + fecha.group(4) + ":" + fecha.group(5));
		}
		String base = clave.toLowerCase(Locale.ROOT);
		String codigo = moneda == null ? null : String.valueOf(moneda);
		Matcher sufijo = CON_MONEDA.matcher(base);
		if (sufijo.matches()) {
			base = sufijo.group(1) != null ? sufijo.group(1) : sufijo.group(2);
			codigo = sufijo.group(3).toUpperCase(Locale.ROOT);
		}
		if (codigo == null || codigo.isBlank() || !IMPORTES.contains(base) || !NUMERO.matcher(crudo).matches()) return crudo;
		java.math.BigDecimal monto = new java.math.BigDecimal(crudo);
		if (monto.stripTrailingZeros().scale() > 2) return crudo;
		return RedaccionDeFilas.plata(monto) + (codigo.equals("ARS") ? "" : " " + codigo);
	}

	private static void quitarSignoPesos(StringBuilder texto) {
		int fin = texto.length();
		while (fin > 0 && texto.charAt(fin - 1) == ' ') fin--;
		if (fin > 0 && texto.charAt(fin - 1) == '$') texto.setLength(fin - 1);
	}

	private static boolean esEscalar(Object valor) {
		return valor != null && !(valor instanceof Map<?, ?>) && !(valor instanceof Iterable<?>);
	}

	/**
	 * Cuantos valores distintos tiene cada campo de texto o identificador ("6 pacientes distintos"). Los campos
	 * numericos no: cuantos importes distintos hay no es un conteo de nada. La referencia solo se publica si
	 * difiere de la cantidad de filas.
	 */
	private void registrarDistintos(String corrida, List<Map<String, Object>> filas, Map<String, String> nuevas) {
		Map<String, Set<String>> porCampo = new LinkedHashMap<>();
		for (Map<String, Object> fila : filas) fila.forEach((clave, valor) -> {
			if (!clave.matches("[A-Za-z_][A-Za-z_0-9]*") || !esEscalar(valor) || valor instanceof Boolean) return;
			String campo = clave.replaceFirst("(_id|Id)$", "");
			boolean esId = !campo.equals(clave);
			// El nombre y el id de la persona caen en el mismo campo: juntos contarian cada una dos veces.
			if (!esId && campo.equals("persona") && fila.get("persona_id") != null) return;
			if (campo.equalsIgnoreCase("id") || campo.equals("moneda")
					|| !esId && (valor instanceof Number || NUMERO.matcher(String.valueOf(valor)).matches())) return;
			porCampo.computeIfAbsent(campo, k -> new java.util.HashSet<>()).add(String.valueOf(valor));
		});
		porCampo.forEach((campo, distintos) -> {
			String n = String.valueOf(distintos.size());
			agregarForma(n, CONTEO);
			conteos.computeIfAbsent(n, k -> new java.util.HashSet<>()).add(normalizar(campo.replace('_', ' ')));
			if (distintos.size() < filas.size()) nuevas.put(corrida + "." + campo + "_distintos", n);
		});
	}

	/** "3 pacientes": el numero va seguido del nombre del campo que cuenta. */
	private boolean esConteoDe(String numero, String oracion) {
		for (String campo : conteos.getOrDefault(numero, Set.of())) {
			List<String> nombres = SINONIMOS_DE_PERSONA.contains(campo) ? SINONIMOS_DE_PERSONA : List.of(campo);
			for (String nombre : nombres) {
				if (Pattern.compile("(?<![\\d.,])" + numero + "\\s+(?:(?:distint[oa]s|diferentes)\\s+)?"
						+ Pattern.quote(nombre) + "(?:s|es)?(?!\\p{L})").matcher(oracion).find()) return true;
			}
		}
		return false;
	}

	private void registrarDatos(Object objeto) {
		if (objeto instanceof Map<?, ?> mapa) mapa.forEach((clave, valor) -> {
			if (valor instanceof String texto && String.valueOf(clave).toLowerCase(Locale.ROOT).matches(".*(servicio|oferta|profesional|paciente|persona|nombre|apellido).*")) {
				Matcher palabras = PALABRA.matcher(normalizar(texto));
				while (palabras.find()) if (!PALABRAS_VACIAS.contains(palabras.group())) datosDeFilas.add(palabras.group());
			} else registrarDatos(valor);
		});
		else if (objeto instanceof Iterable<?> lista) lista.forEach(this::registrarDatos);
	}

	/** Tiene al menos una cifra y todas valen cero (sin contar ids). */
	private static boolean cifrasEnCero(Map<String, Object> fila) {
		boolean alguna = false;
		for (var e : fila.entrySet()) {
			String k = e.getKey().toLowerCase(Locale.ROOT);
			if (k.equals("id") || k.endsWith("id")) continue;
			String v = String.valueOf(e.getValue());
			if (e.getValue() instanceof Number || NUMERO.matcher(v).matches()) {
				alguna = true;
				if (new java.math.BigDecimal(v).signum() != 0) return false;
			}
		}
		return alguna;
	}

	private void registrarFormas(Object objeto, String fila) {
		if (objeto instanceof Map<?, ?> mapa) mapa.forEach((clave, valor) -> {
			String k = String.valueOf(clave).toLowerCase(Locale.ROOT);
			if (valor instanceof Map<?, ?> || valor instanceof Iterable<?>) registrarFormas(valor, fila);
			else if (valor != null && !k.equals("id") && !k.endsWith("_id") && !k.endsWith("id")) formasDe(k, String.valueOf(valor).strip(), fila);
		});
		else if (objeto instanceof Iterable<?> lista) lista.forEach(elemento -> registrarFormas(elemento, fila));
	}

	private void formasDe(String clave, String valor, String fila) {
		if (valor.isBlank()) return;
		agregarForma(valor, fila);
		Matcher fecha = FECHA_HORA.matcher(valor);
		if (fecha.matches()) {
			String d = fecha.group(3), m = fecha.group(2);
			agregarForma(d + "/" + m, fila);
			agregarForma(Integer.parseInt(d) + "/" + Integer.parseInt(m), fila);
			agregarForma(d + "/" + m + "/" + fecha.group(1), fila);
			agregarForma(fecha.group(1) + "-" + m + "-" + d, fila);
			if (fecha.group(4) != null) {
				agregarForma(fecha.group(4) + ":" + fecha.group(5), fila);
				agregarForma(Integer.parseInt(fecha.group(4)) + ":" + fecha.group(5), fila);
			}
		}
		Matcher dia = DIA.matcher(valor);
		if (dia.matches()) {
			String d = dia.group(2), m = dia.group(3);
			agregarForma(dia.group(1), fila);
			agregarForma(d + "/" + m, fila);
			agregarForma(Integer.parseInt(d) + "/" + Integer.parseInt(m), fila);
			agregarForma(dia.group(1) + " " + Integer.parseInt(d) + "/" + Integer.parseInt(m), fila);
		}
		if (NUMERO.matcher(valor).matches()) {
			java.math.BigDecimal n = new java.math.BigDecimal(valor).stripTrailingZeros();
			String plano = n.toPlainString();
			agregarForma(plano, fila);
			if (NUMERO_SUELTO.matcher(plano).matches())
				etiquetasDeNumero.computeIfAbsent(plano, k -> new java.util.HashSet<>()).add(normalizar(clave.replace('_', ' ')));
			if (n.scale() <= 0 && n.abs().compareTo(java.math.BigDecimal.valueOf(1000)) >= 0) {
				agregarForma(String.format(Locale.ROOT, "%,d", n.longValueExact()).replace(',', '.'), fila);
			}
			// Un monto con centavos como se escribe acá: "30.000,00" o "30000,00" por 30000.00.
			if (n.scale() <= 2) {
				java.math.BigDecimal dos = n.setScale(2);
				long entero = dos.longValue();
				String centavos = String.format(Locale.ROOT, "%02d", dos.subtract(java.math.BigDecimal.valueOf(entero)).abs().movePointRight(2).intValueExact());
				agregarForma(entero + "," + centavos, fila);
				agregarForma(String.format(Locale.ROOT, "%,d", entero).replace(',', '.') + "," + centavos, fila);
			}
		}
		if (CLAVE_DE_NOMBRE.matcher(clave).matches()) {
			String[] partes = valor.split(",", 2);
			if (partes.length == 2) {
				agregarForma(partes[1].strip() + " " + partes[0].strip(), fila);
				agregarForma(partes[0].strip() + " " + partes[1].strip(), fila);
			}
			Matcher palabras = PALABRA.matcher(valor);
			while (palabras.find()) if (palabras.group().length() >= 3) agregarForma(palabras.group(), fila);
		}
	}

	private void agregarForma(String forma, String fila) {
		String normal = normalizar(forma).strip();
		if (!normal.isEmpty()) formas.computeIfAbsent(normal, k -> new java.util.HashSet<>()).add(fila);
	}

	/** Las citas literales de una oracion: tramos cubiertos y filas posibles de cada una. */
	private record Citas(String resto, List<Set<String>> filas, List<Set<String>> numerosSueltos, List<String> numeros) { }

	/** El numero es la cantidad de valores distintos de algun campo. */
	private static final String CONTEO = "conteo";
	/** Sufijo de las formas que son de toda una consulta: valen solas o con una fila de esa consulta. */
	private static final String DE_LA_CONSULTA = ".*";
	private static final List<String> SINONIMOS_DE_PERSONA = List.of("paciente", "persona", "participante");
	private final Map<String, Set<String>> conteos = new java.util.HashMap<>();
	private final Map<String, Set<String>> filasDeConsulta = new java.util.HashMap<>();
	private final Set<String> deResumen = new java.util.HashSet<>();
	private final Set<String> sedes = new java.util.HashSet<>();

	private static final Pattern NUMERO_SUELTO = Pattern.compile("^\\d{1,3}$");
	/** El numero que abre una linea de una lista, tambien dentro de una cita ("> 1."), como se copia el manual. */
	private static final Pattern ENUMERACION = Pattern.compile("(?m)^(\\s*(?:>\\s*)*)\\d{1,2}[.)](?=\\s)");

	private Citas citasLiterales(String oracion) {
		char[] resto = oracion.toCharArray();
		List<Set<String>> filas = new ArrayList<>();
		List<Set<String>> numerosSueltos = new ArrayList<>();
		List<String> numeros = new ArrayList<>();
		List<String> candidatas = formas.keySet().stream().sorted((a, b) -> b.length() - a.length()).toList();
		for (String forma : candidatas) {
			int desde = 0;
			while ((desde = new String(resto).indexOf(forma, desde)) >= 0) {
				int hasta = desde + forma.length();
				boolean borde = (desde == 0 || !Character.isLetterOrDigit(resto[desde - 1]))
						&& (hasta == resto.length || !Character.isLetterOrDigit(resto[hasta]));
				if (borde) {
					for (int i = desde; i < hasta; i++) resto[i] = ' ';
					// Un número corto suelto ("2") puede coincidir por azar con un campo cualquiera: vale
					// solo si es un total o si la oración ancla la fila con otro dato.
					(NUMERO_SUELTO.matcher(forma).matches() ? numerosSueltos : filas).add(formas.get(forma));
					if (NUMERO_SUELTO.matcher(forma).matches()) numeros.add(forma);
				}
				desde = hasta;
			}
		}
		return new Citas(new String(resto), filas, numerosSueltos, numeros);
	}

	Resultado verificar(String texto) {
		Matcher matcher = MARCADOR.matcher(texto);
		StringBuilder marco = new StringBuilder();
		StringBuilder renderizado = new StringBuilder();
		List<String> filasDeMarcadores = new ArrayList<>();
		int fin = 0;
		while (matcher.find()) {
			String previo = texto.substring(fin, matcher.start());
			renderizado.append(previo);
			String ref = matcher.group(1);
			String valor = valores.get(ref);
			if (valor == null) return new Resultado(null, "marcador inexistente", "marcador_inexistente");
			String[] partes = ref.split("\\.");
			String fila = partes[1].matches("f\\d+") ? partes[0] + "." + partes[1]
					: deResumen.contains(ref) ? partes[0] + DE_LA_CONSULTA : "*";
			// El marcador queda en el marco como una seña con su fila, para la regla de una fila por oración.
			marco.append(previo).append(" \u0001").append(filasDeMarcadores.size()).append("\u0002 ");
			filasDeMarcadores.add(fila);
			// El importe ya sale con "$": si el modelo lo escribio antes del marcador, no se repite.
			if (valor.startsWith("$ ") || valor.startsWith("-$ ")) quitarSignoPesos(renderizado);
			renderizado.append(valor);
			fin = matcher.end();
		}
		String resto = texto.substring(fin);
		marco.append(resto);
		renderizado.append(resto);
		if (marco.indexOf("{{") >= 0 || marco.indexOf("}}") >= 0)
			return new Resultado(null, "marcador inexistente o inválido", "marcador_inexistente");

		StringBuilder libre = new StringBuilder();
		boolean citaDatos = !filasDeMarcadores.isEmpty();
		// Cada oración o línea es independiente; una lista conserva sus propias filas.
		// "1. Entrá a…": el número de un paso de una lista no es un dato.
		String sinEnumeracion = ENUMERACION.matcher(marco).replaceAll("$1- ");
		for (String oracion : FIN_DE_ORACION.split(normalizar(sinEnumeracion))) {
			List<Set<String>> restricciones = new ArrayList<>();
			// Citas que son de toda una consulta: no anclan una fila, pero no se cruzan con filas de otra.
			List<Set<String>> resumenes = new ArrayList<>();
			Matcher senas = Pattern.compile("\u0001(\\d+)\u0002").matcher(oracion);
			boolean sinMarcadores = !senas.find();
			senas.reset();
			while (senas.find()) restringir(Set.of(filasDeMarcadores.get(Integer.parseInt(senas.group(1)))), restricciones, resumenes);
			Citas citas = citasLiterales(senas.replaceAll(" "));
			List<Set<String>> deFilas = citas.filas().stream()
					.filter(r -> !r.equals(Set.of(CONTEXTO)) && !r.equals(Set.of(PERIODO)) && !r.equals(Set.of(ENLACE))).toList();
			boolean conContexto = citas.filas().stream().anyMatch(r -> r.equals(Set.of(CONTEXTO)));
			for (Set<String> r : deFilas) restringir(r, restricciones, resumenes);
			boolean anclada = !restricciones.isEmpty();
			for (int i = 0; i < citas.numerosSueltos().size(); i++) {
				Set<String> numero = citas.numerosSueltos().get(i);
				String cifra = citas.numeros().get(i);
				if (numero.contains("*") || sinMarcadores && cifrasDePasajes.contains(cifra)) continue;
				// Un conteo vale solo si la oracion no habla de una fila: "Ana tiene 3 turnos" no es el total de nadie.
				if (numero.contains(CONTEO) && !anclada && esConteoDe(cifra, oracion)) continue;
				List<Set<String>> filasDelNumero = new ArrayList<>();
				boolean soloConteo = numero.stream().allMatch(CONTEO::equals);
				restringir(numero, filasDelNumero, resumenes);
				// "Tope mensual: 2 sesiones": el número va con la etiqueta de su campo, no es una coincidencia.
				if (soloConteo || !filasDelNumero.isEmpty() && !anclada && !conEtiqueta(cifra, oracion))
					return new Resultado(null, "número suelto que no es un total de la consulta: «" + cifra + "»", "digitos");
				restricciones.addAll(filasDelNumero);
			}
			if (conContexto && !restricciones.isEmpty())
				return new Resultado(null, "la fecha de hoy o el período no son datos de una fila", "digitos");
			if (!deFilas.isEmpty() || !citas.numerosSueltos().isEmpty()) citaDatos = true;
			Set<String> posibles = null;
			for (Set<String> r : restricciones) {
				if (posibles == null) posibles = new java.util.HashSet<>(r);
				else posibles.retainAll(r);
				if (posibles.isEmpty())
					return new Resultado(null, "datos de filas distintas en una oración", "filas_distintas");
			}
			if (posibles != null) for (Set<String> consultas : resumenes) {
				posibles.removeIf(fila -> !consultas.contains(fila.substring(0, fila.indexOf('.'))));
				if (posibles.isEmpty())
					return new Resultado(null, "datos de filas distintas en una oración", "filas_distintas");
			}
			String suelto = sinNombresDePantalla(citas.resto());
			libre.append(sinMarcadores ? sinLoDeLosPasajes(suelto) : suelto).append('\n');
		}
		Matcher cifra = Pattern.compile("\\S*\\d\\S*").matcher(libre);
		if (cifra.find()) return new Resultado(null, "dígitos que no son datos de las filas: «" + cifra.group() + "»", "digitos");
		if (!citaDatos && ultimoTotal > 0 && !ultimaEnCero && NEGACION.matcher(libre).find())
			return new Resultado(null, "niega datos pero la ultima busqueda trajo filas; citalas con marcadores", "niega_datos");
		Matcher palabras = PALABRA.matcher(libre);
		while (palabras.find()) {
			String palabra = palabras.group();
			if ((NOMBRES.contains(palabra) || nombresOrganizacion.contains(palabra)) && !palabrasDeLaPregunta.contains(palabra))
				return new Resultado(null, "nombre que no está en las filas de esta consulta: «" + palabra + "»", "nombre");
			// Dos reglas a propósito: un día, mes o estado (DATOS) siempre es un dato; la excepción de DOMINIO vale
			// solo para las palabras que son dato porque las trae una fila.
			if (DATOS.contains(palabra) || (datosDeFilas.contains(palabra) && !DOMINIO.contains(palabra)))
				return new Resultado(null, "dato fuera de marcadores: «" + palabra + "»", "fuera_de_vocabulario");
		}
		String diaRelativo = diaRelativoIncoherente(renderizado.toString());
		if (diaRelativo != null) return new Resultado(null, diaRelativo, "dia_relativo");
		return new Resultado(renderizado.toString(), null, null);
	}

	/**
	 * Lo que una cita exige: filas posibles ({@code filas}) o, si es solo de consultas, cuales ({@code resumenes}).
	 * Un total ({@code *}) no exige nada.
	 */
	private void restringir(Set<String> origen, List<Set<String>> filas, List<Set<String>> resumenes) {
		if (origen.contains("*")) return;
		Set<String> posibles = new java.util.HashSet<>();
		Set<String> consultas = new java.util.HashSet<>();
		for (String marca : origen) {
			if (marca.equals(CONTEXTO) || marca.equals(PERIODO) || marca.equals(ENLACE) || marca.equals(CONTEO)) continue;
			if (marca.endsWith(DE_LA_CONSULTA)) consultas.add(marca.substring(0, marca.length() - DE_LA_CONSULTA.length()));
			else posibles.add(marca);
		}
		if (posibles.isEmpty()) {
			if (!consultas.isEmpty()) resumenes.add(consultas);
			return;
		}
		consultas.forEach(c -> posibles.addAll(filasDeConsulta.getOrDefault(c, Set.of())));
		filas.add(posibles);
	}

	/** Los nombres de pantallas del manual y de la sede activa no son datos ni personas. */
	private String sinNombresDePantalla(String oracion) {
		String limpia = oracion;
		for (String sede : sedes) limpia = sinFrase(limpia, sede);
		// Un titulo con digitos no se quita: se llevaria cifras antes del control de digitos.
		for (String titulo : titulos) if (titulo.chars().noneMatch(Character::isDigit)) limpia = sinFrase(limpia, titulo);
		return limpia;
	}

	private static String sinFrase(String oracion, String frase) {
		return oracion.replaceAll("(?<![\\p{L}\\d])" + Pattern.quote(frase) + "(?![\\p{L}\\d])", " ");
	}

	/** Solo con una única fila en toda la consulta: con varias, "hubo 4 atenciones" no dice de cuál es el 4. */
	private boolean conEtiqueta(String numero, String oracion) {
		if (filasRegistradas != 1) return false;
		for (String etiqueta : etiquetasDeNumero.getOrDefault(numero, Set.of())) {
			List<String> palabras = java.util.Arrays.stream(etiqueta.split("\\s+")).filter(w -> w.length() >= 3).toList();
			if (!palabras.isEmpty() && palabras.stream().allMatch(oracion::contains)) return true;
		}
		return false;
	}

	private java.time.LocalDate hoy;
	private static final Pattern DIA_RELATIVO = Pattern.compile("(?<!\\p{L})(anteayer|antes de ayer|ayer|hoy)(?!\\p{L})");
	private static final Pattern DIA_MES = Pattern.compile("(?<!\\d)(\\d{1,2})/(\\d{1,2})(?![\\d/])");

	/**
	 * "Ayer, domingo 06/12" cuando hoy es 06/12: la fecha sale de una fila, pero el día relativo es del modelo y la
	 * contradice. Se mira cada oración por separado y solo hoy, ayer y anteayer ("mañana" también es la mañana).
	 */
	private String diaRelativoIncoherente(String texto) {
		if (hoy == null) return null;
		for (String oracion : FIN_DE_ORACION.split(normalizar(texto))) {
			Matcher relativo = DIA_RELATIVO.matcher(oracion);
			if (!relativo.find()) continue;
			java.time.LocalDate esperado = switch (relativo.group(1)) {
				case "hoy" -> hoy;
				case "ayer" -> hoy.minusDays(1);
				default -> hoy.minusDays(2);
			};
			if (DIA_RELATIVO.matcher(oracion).results().map(MatchResult::group).distinct().count() > 1) continue;
			// "del 01/12 al 07/12, todas hoy": las fechas de un rango consultado dicen que se busco, no cuando es "hoy".
			// Solo si el rango termina en ese dia; cualquier otra fecha de la oracion se sigue comparando.
			String sinRangos = oracion;
			for (var rango : rangosConsultados.entrySet())
				if (rango.getValue().equals(esperado)) sinRangos = sinFrase(sinRangos, rango.getKey());
			Matcher fecha = DIA_MES.matcher(sinRangos);
			while (fecha.find()) {
				int dia = Integer.parseInt(fecha.group(1)), mes = Integer.parseInt(fecha.group(2));
				if (dia != esperado.getDayOfMonth() || mes != esperado.getMonthValue())
					return "dice '" + relativo.group(1) + "' junto a una fecha que no es ese día";
			}
		}
		return null;
	}

	static String presentar(Map<String, Object> fila) {
		return presentar(fila, null);
	}

	private static String presentar(Map<String, Object> fila, java.time.LocalDate hoy) {
		List<String> campos = new ArrayList<>();
		Set<String> usados = new java.util.HashSet<>();
		Object dia = fila.get("dia"), inicio = fila.get("inicio");
		if (dia != null) {
			String hora = inicio == null ? "" : String.valueOf(inicio).replaceFirst("^.*[ T](\\d{2}:\\d{2})(?::\\d{2})?$", "$1");
			campos.add(String.valueOf(dia) + (hora.isBlank() ? "" : " " + hora));
			usados.add("dia"); usados.add("inicio"); usados.add("hora");
		}
		for (String clave : List.of("persona", "servicio", "profesional", "estado")) {
			if (fila.get(clave) != null) { campos.add(clave + ": " + publicar(clave, fila.get(clave), null, hoy)); usados.add(clave); }
		}
		fila.forEach((k, v) -> {
			if (v == null || usados.contains(k) || k.toLowerCase(Locale.ROOT).endsWith("_id") || k.endsWith("Id") || k.equalsIgnoreCase("id")) return;
			if (v instanceof Iterable<?> lista) {
				for (Object elemento : lista) if (elemento instanceof Map<?, ?> mapa) {
					Map<String, Object> anidada = new LinkedHashMap<>();
					mapa.forEach((clave, valor) -> anidada.put(String.valueOf(clave), valor));
					String texto = presentar(anidada, hoy); if (!texto.isBlank()) campos.add(texto);
				}
			} else if (!(v instanceof Map<?, ?>)) campos.add(k.replace('_', ' ') + ": " + (v instanceof Boolean b ? (b ? "sí" : "no") : publicar(k, v, fila.get("moneda"), hoy)));
		});
		return String.join(", ", campos);
	}

	private static Set<String> cargarNombres() {
		try (var entrada = VerificadorDeRespuesta.class.getResourceAsStream("/asistente/nombres-frecuentes.txt")) {
			if (entrada == null) throw new IllegalStateException("Falta el diccionario de nombres");
			String texto = new String(entrada.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			return Set.copyOf(java.util.Arrays.asList(normalizar(texto).strip().split("\\s+")));
		}
		catch (java.io.IOException e) {
			throw new IllegalStateException("No se pudo leer el diccionario de nombres", e);
		}
	}

	/** Sustantivos del sistema: aunque un servicio de una fila los contenga, no son su dato. No excusan un nombre. */
	private static final Set<String> DOMINIO = Set.of("agenda", "atencion", "atenciones", "caja", "clase", "clases",
			"cobertura", "coberturas", "egresos", "practica", "practicas", "recepcion", "reportes", "sede", "servicio",
			"servicios", "turno", "turnos");
	private static final Set<String> TITULOS_DEL_MANUAL = cargarTitulos(
			new org.springframework.core.io.support.PathMatchingResourcePatternResolver());

	/**
	 * Si no se pueden leer, queda vacio: el verificador es mas estricto. Lanzar en un inicializador estatico
	 * dejaria la clase, y con ella el asistente, sin poder usarse hasta reiniciar.
	 */
	static Set<String> cargarTitulos(org.springframework.core.io.support.ResourcePatternResolver recursos) {
		try {
			Set<String> titulos = new java.util.HashSet<>();
			for (var ficha : recursos.getResources("classpath:manual/*.md")) {
				try (var entrada = ficha.getInputStream()) {
					new String(entrada.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
							.filter(l -> l.startsWith("titulo:")).findFirst()
							.ifPresent(l -> titulos.add(normalizar(l.substring("titulo:".length())).strip()));
				}
			}
			return Set.copyOf(titulos);
		}
		catch (java.io.IOException | RuntimeException e) {
			log.warn("No se pudieron leer los titulos del manual ({}): el verificador queda mas estricto",
					e.getClass().getSimpleName());
			return Set.of();
		}
	}

	private static String normalizar(String texto) {
		return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
	}

	record Resultado(String texto, String error, String categoria) { }
}
