package com.akine.assistant.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contrasta lo que propuso el modelo con lo que se dicto, sin usar el modelo (plan de dictado de la
 * ficha, seccion 2). Cada item trae la {@code cita} del dictado de donde sale, y lo que no pasa el
 * control se descarta sin error: el dictado no se pierde porque lo que ninguna cita cubre vuelve como
 * observacion {@link OrigenDeItemDeFicha#SIN_UBICAR}.
 *
 * <p>Las reglas, en orden:
 * <ol>
 * <li><b>Cita textual</b>: la cita, normalizada ({@link TextoDeDictado#normalizar}), esta contenida en el
 * dictado normalizado. Si no, se descarta.</li>
 * <li><b>Valor dentro de la cita</b>: el texto sale de la cita ({@link ControlDelDictado#estaDicho}); el
 * peso y la altura son un numero que la cita dice (la altura tambien en metros, "1,84" es 184 cm). Un
 * anio o una zona que la cita no dice se quitan, y el item queda sin ellos. Lo mismo las veces por
 * semana del detalle de la actividad ({@link #frecuenciasDe}): si la cita dice la frecuencia y el modelo
 * no la puso, se completa desde la cita. El valor del detalle es su cita sin la frecuencia que paso a
 * veces por semana ({@link #valorDelDetalle}): lo que el modelo deja afuera ("los fines de semana") no se pierde.</li>
 * <li><b>Rangos y catalogos</b>: los de la API ({@link CatalogoDeLaFicha}). Una condicion con un codigo
 * que no esta en la lista pasa a {@code OTRA_CONDICION} con el texto de la cita.</li>
 * <li><b>Negacion</b>: un negador antes del valor y en la misma frase de la cita ("no es sedentario",
 * "sin alergias conocidas") manda el item a observaciones como {@code NEGADO}. "No, el peso son 82" se
 * carga: la coma corta la frase. Una condicion de la lista negada ("no es hipertenso", "niega diabetes")
 * no va a observaciones: vuelve como {@code CONDICION} {@code NEGADO} con su codigo, para que la pantalla
 * la saque ({@link NegacionDeCondiciones}). Vale lo proponga el modelo (con {@code "negado": true} o no) o
 * quede en un tramo sin cubrir. Si el modelo dice negado y la cita no lo niega, el item se descarta.</li>
 * <li><b>Duplicados</b>: misma descripcion normalizada en el mismo campo y tipo, uno. Varios detalles de
 * la actividad se unen en uno ({@link #unirDetalles}): el detalle es un solo campo y cada actividad dicha
 * cuenta. En los demas campos de un solo valor (peso, altura, actividad...) queda el ultimo dicho: una
 * correccion.</li>
 * <li><b>Una cita, un dato</b>: dos items de campos distintos que se solapan en el dictado, queda el de
 * mayor prioridad; el otro va a observaciones como {@code SIN_UBICAR} para no perder lo que decia. La
 * actividad y su detalle pueden compartir cita.</li>
 * <li><b>Cobertura</b>: las frases cuyas palabras ninguna cita cubrio. Solo cubre la cita de lo que queda
 * en la salida: la de un item que se descarta en cualquier paso (duplicado, correccion, detalle que no
 * entra) vuelve a observaciones, salvo que sus palabras ya esten todas en la cita del que lo reemplazo. La
 * unica excepcion: el valor que el que dicta corrigio en el acto ("pesa 80, no, perdón, 82"), si el valor
 * nuevo es del mismo campo y sale ({@link #corregidos}).</li>
 * </ol>
 *
 * <p>Una frase de mas en observaciones se borra con una tecla; un dato clinico perdido o inventado, no.
 */
final class ControlDeLaFicha {

	static final Set<String> NEGADORES = Set.of("no", "niega", "sin", "nunca", "nada", "ningun", "ninguna");

	/** De mayor a menor prioridad cuando dos campos comparten una cita. */
	private static final List<CampoDeFicha> PRIORIDAD = List.of(CampoDeFicha.PESO, CampoDeFicha.ALTURA,
			CampoDeFicha.ACTIVIDAD, CampoDeFicha.DETALLE_ACTIVIDAD, CampoDeFicha.OCUPACION,
			CampoDeFicha.ANTECEDENTE, CampoDeFicha.CONDICION, CampoDeFicha.OTRA_CONDICION,
			CampoDeFicha.OBSERVACION);

	/** Campos con un solo valor en la ficha: si se dictan dos, el ultimo es la correccion. */
	private static final Set<CampoDeFicha> DE_UN_SOLO_VALOR = EnumSet.of(CampoDeFicha.OCUPACION,
			CampoDeFicha.PESO, CampoDeFicha.ALTURA, CampoDeFicha.ACTIVIDAD, CampoDeFicha.DETALLE_ACTIVIDAD);

	/** "Nada de actividad", "sin actividad" y "no hace actividad" son el sedentarismo dicho con un negador: no lo niegan. */
	private static final Pattern SEDENTARISMO_DICHO = Pattern.compile(
			"\\b(?:nada de|sin) (?:actividad|deporte|ejercicio)\\b"
					+ "|\\bno (?:hace|practica|realiza) (?:ningun |ninguna |nada de )?(?:actividad|deporte|ejercicio)\\b");
	private static final Pattern ANIO_PARTIDO = Pattern.compile("(?<!\\d)(19|20)\\s*[-.]?\\s*(\\d{2})(?!\\d)");
	private static final Pattern ANIO_DE_DOS_CIFRAS = Pattern.compile("\\b(?:en el|del) (\\d{2})(?!\\d)");
	private static final Pattern Y_MEDIO = Pattern.compile(
			"(\\d+)\\s*(?:kilos?|kgs?|kilogramos?|centimetros?|cm)?\\s+y\\s+medio\\b");
	private static final Pattern METRO_Y_MEDIO = Pattern.compile("(?<!\\p{L})(?:1|un|uno)\\s+metros?\\s+y\\s+medio\\b");
	/** La raiz con la que se compara cada palabra de un valor con su cita. */
	private static final int RAIZ_DE_VALOR = 4;
	private static final Pattern CORTE_DE_FRASE = Pattern.compile("[.,;:!?¿¡()]+");
	private static final Pattern NO_ALFANUMERICO_NI_CORTE = Pattern.compile("[^a-z0-9|]+");
	private static final Pattern NUMERO = Pattern.compile("(\\d+)(?:[.,](\\d+))?");
	private static final Pattern NUMERO_CON_UNIDAD = Pattern.compile(
			"(\\d{1,3})(?:[.,](\\d{1,2}))?\\s*(?:kg|kgs|kilos?|kilogramos?|cm|centimetros?)?");
	private static final Pattern ALTURA = Pattern.compile(
			"(\\d{1,3})(?:[.,](\\d{1,2}))?(?:\\s*(?:m\\b|metros?)?\\s*(?:con\\s*)?(\\d{1,2})\\b)?");
	private static final Pattern UN_METRO = Pattern.compile(
			"(?<!\\p{L})(?:un|uno)(?=(?:\\s+metros?)?\\s+(?:con\\s+)?\\d)", Pattern.UNICODE_CASE);
	/** Una palabra con contenido: no pesa una "y" o un "de" (ni para negar ni para pisar una cita). */
	private static final int LARGO_DE_PALABRA_CON_CONTENIDO = 4;
	private static final int RAIZ = 5;
	private static final Logger log = LoggerFactory.getLogger(ControlDeLaFicha.class);
	/** "3 veces por semana", "dos o tres veces a la semana", "1 vez x semana", "tres veces semanales". */
	private static final String SEMANA = "\\s+(?:(?:por|a|en)\\s+(?:la\\s+)?semana|x\\s+semana|semanal(?:es)?)(?!\\p{L})";
	private static final Pattern VECES_POR_SEMANA = Pattern.compile(
			"(?<![\\d.,])(\\d+)(?:\\s+(?:o|u|a)\\s+(\\d+))?\\s+(?:vez|veces)" + SEMANA);
	/** Las frecuencias que se dicen sin un numero, con su valor fijo. */
	private static final Map<Pattern, Integer> FRECUENCIAS_FIJAS = Map.of(
			Pattern.compile("(?<!\\p{L})un par de veces" + SEMANA), 2,
			Pattern.compile("(?<!\\p{L})todos los dias(?!\\p{L})"), 7,
			Pattern.compile("(?<!\\p{L})de lunes a viernes(?!\\p{L})"), 5,
			Pattern.compile("(?<!\\p{L})dias? por medio(?!\\p{L})"), 3);
	static final int VECES_POR_SEMANA_MIN = 1;
	static final int VECES_POR_SEMANA_MAX = 7;
	/** El fin de una frase: la coma no lo es ("dos cesareas, en 1976 y en 1980"). */
	private static final Pattern FIN_DE_FRASE = Pattern.compile("[.;!?\\n]");

	private ControlDeLaFicha() {
	}

	static PropuestaDeFicha controlar(String dictado, List<ItemDeFicha> propuestos) {
		return controlar(dictado, propuestos, Year.now().getValue());
	}

	static PropuestaDeFicha controlar(String dictado, List<ItemDeFicha> propuestos, int anioActual) {
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);
		List<String> dictadoPalabras = TextoDeDictado.palabras(unidades);
		// Donde quedo cada cita, para que dos items con la misma frase dicha dos veces tomen cada uno la suya.
		List<int[]> rangos = new ArrayList<>();
		// Lo que cubre la cobertura: solo las citas de lo que sale (ver Perdido).
		List<int[]> cubiertos = new ArrayList<>();
		List<Aceptado> validos = new ArrayList<>();
		Map<String, ItemDeFicha> negados = new LinkedHashMap<>();
		Map<String, ItemDeFicha> condicionesNegadas = new LinkedHashMap<>();
		for (ItemDeFicha propuesto : propuestos) {
			List<String> citaPalabras = TextoDeDictado.palabras(TextoDeDictado.unidades(propuesto.cita()));
			int[] rango = citaPalabras.isEmpty() ? null : rango(dictadoPalabras, citaPalabras, rangos);
			Valido valido = validar(propuesto, rango == null ? null : fraseDe(dictado, unidades, rango), anioActual);
			if (valido == null) {
				continue;
			}
			rangos.add(rango);
			boolean afirmaNegado = propuesto.origen() == OrigenDeItemDeFicha.NEGADO;
			boolean esNegado = propuesto.campo() != CampoDeFicha.OBSERVACION && negado(valido.item());
			if ((afirmaNegado || esNegado || propuesto.campo() == CampoDeFicha.OBSERVACION)
					&& negarCondiciones(propuesto.cita(), fraseDe(dictado, unidades, rango).texto(), condicionesNegadas)) {
				anotar(propuesto, "condicion negada: va como CONDICION NEGADO");
				cubiertos.add(rango);
				continue;
			}
			if (afirmaNegado && !esNegado) {
				// El modelo dice que se nego, pero el control no ve la negacion: no se carga como afirmada.
				anotar(propuesto, "negado segun el modelo, sin negador en la cita");
				rangos.remove(rangos.size() - 1);
				continue;
			}
			if (esNegado) {
				anotar(propuesto, "negado: va a observaciones como NEGADO");
				negados.putIfAbsent(TextoDeDictado.normalizar(propuesto.cita()),
						ItemDeFicha.observacion(propuesto.cita().strip(), OrigenDeItemDeFicha.NEGADO));
				cubiertos.add(rango);
				continue;
			}
			ItemDeFicha item = valido.item();
			if (valido.fueraDeCatalogo()) {
				anotar(propuesto, "condicion fuera de la lista: pasa a OTRA_CONDICION");
				item = new ItemDeFicha(CampoDeFicha.OTRA_CONDICION, null, propuesto.cita().strip(), null, null,
						item.cita(), OrigenDeItemDeFicha.MODELO);
			}
			validos.add(new Aceptado(item, validos.size(), List.of(rango)));
		}

		List<Perdido> perdidos = new ArrayList<>();
		Map<Aceptado, Aceptado> unidoEn = new IdentityHashMap<>();
		List<Aceptado> sinRepetir = ultimoDeCadaCampo(
				unirDetalles(sinDuplicados(validos, perdidos), dictado, unidades, unidoEn), perdidos);
		List<ItemDeFicha> sinUbicar = new ArrayList<>();
		Set<Aceptado> salen = Collections.newSetFromMap(new IdentityHashMap<>());
		List<Aceptado> firmes = unaCitaUnDato(sinRepetir, dictadoPalabras, sinUbicar, salen);
		salen.forEach(a -> cubiertos.addAll(a.tramos()));
		// Lo que el que dicta corrigio ("pesa 80, no, perdon, 82") no es informacion perdida: no vuelve.
		List<int[]> corregidos = corregidos(dictado, unidades, firmes);
		cubiertos.addAll(corregidos);
		for (Perdido p : perdidos) {
			// Solo si el ganador sale (solo o unido a otro detalle): si tambien se pierde, su cita y la del
			// perdedor vuelven por cobertura.
			Aceptado ganador = p.ganador() == null ? null : unidoEn.getOrDefault(p.ganador(), p.ganador());
			if (ganador != null && salen.contains(ganador)
					&& dichoEn(p.perdedor().item().cita(), p.ganador().item().cita())) {
				cubiertos.addAll(p.perdedor().tramos());
			}
			else if (p.perdedor().tramos().stream().allMatch(t -> dentroDeAlguno(t, corregidos))) {
				anotar(p.perdedor().item(), "valor corregido por el que dicta: se descarta sin observacion");
			}
			else {
				anotar(p.perdedor().item(), "descartado: su cita vuelve por cobertura");
			}
		}

		List<String> sinCubrir = sinCubrirSinCondicionesNegadas(dictado, cubiertos, condicionesNegadas);

		List<ItemDeFicha> items = new ArrayList<>();
		firmes.stream().sorted(Comparator.comparingInt(Aceptado::orden)).forEach(a -> items.add(a.item()));
		items.addAll(condicionesNegadas.values());
		items.addAll(negados.values());
		Set<String> yaDichas = new LinkedHashSet<>();
		for (ItemDeFicha perdido : sinUbicar) {
			if (yaDichas.add(TextoDeDictado.normalizar(perdido.valor()))) {
				items.add(perdido);
			}
		}
		for (String frase : sinCubrir) {
			if (yaDichas.add(TextoDeDictado.normalizar(frase))) {
				items.add(ItemDeFicha.observacion(frase, OrigenDeItemDeFicha.SIN_UBICAR));
			}
		}
		return new PropuestaDeFicha(items);
	}

	// ------------------------------------------------------------------ condiciones negadas

	/**
	 * Si la cita niega condiciones de la lista ({@link NegacionDeCondiciones}), las suma a
	 * {@code condicionesNegadas} con la cita de la negacion y devuelve {@code true} cuando eso es todo lo
	 * que dice la cita. Si la cita dice algo mas ("no tiene diabetes ni alergias"), devuelve {@code false}
	 * y el item sigue su camino (a observaciones): lo demas no se pierde.
	 */
	private static boolean negarCondiciones(String cita, String frase, Map<String, ItemDeFicha> condicionesNegadas) {
		if (NegacionDeCondiciones.noAplica(frase) || NegacionDeCondiciones.noAplica(cita)) {
			return false;
		}
		List<NegacionDeCondiciones.Negada> negadas = NegacionDeCondiciones.en(cita);
		if (negadas.isEmpty()) {
			return false;
		}
		StringBuilder resto = new StringBuilder();
		int desde = 0;
		for (NegacionDeCondiciones.Grupo g : NegacionDeCondiciones.agrupar(cita, negadas)) {
			String negacion = cita.substring(g.inicio(), g.fin()).strip();
			g.codigos().forEach(c -> condicionesNegadas.putIfAbsent(c, ItemDeFicha.condicionNegada(c, negacion)));
			resto.append(cita, desde, g.inicio()).append(' ');
			desde = g.fin();
		}
		resto.append(cita.substring(desde));
		return !NegacionDeCondiciones.tieneContenido(resto.toString());
	}

	/**
	 * Lo que ninguna cita cubrio ({@link CoberturaDeLaFicha#sinUbicar}), salvo las negaciones de condiciones
	 * de la lista: esas van como {@code CONDICION} {@code NEGADO} y no a observaciones. Lo que el tramo dice
	 * ademas de la negacion ("no tiene diabetes y le duele la rodilla") sigue saliendo como observacion.
	 */
	private static List<String> sinCubrirSinCondicionesNegadas(String dictado, List<int[]> rangos,
			Map<String, ItemDeFicha> condicionesNegadas) {
		List<String> resultado = new ArrayList<>();
		int desde = 0;
		for (String tramo : CoberturaDeLaFicha.sinUbicar(dictado, rangos)) {
			int inicio = dictado.indexOf(tramo, desde);
			if (inicio < 0) {
				inicio = dictado.indexOf(tramo);
			}
			if (inicio < 0) {
				resultado.add(tramo);
				continue;
			}
			desde = inicio + tramo.length();
			resultado.addAll(sinCondicionesNegadas(dictado, inicio, inicio + tramo.length(), condicionesNegadas));
		}
		return resultado;
	}

	/** El tramo {@code [inicio, fin)} del dictado sin sus negaciones de condiciones: lo que queda con contenido. */
	private static List<String> sinCondicionesNegadas(String dictado, int inicio, int fin,
			Map<String, ItemDeFicha> condicionesNegadas) {
		String tramo = dictado.substring(inicio, fin);
		int fraseDesde = inicio;
		while (fraseDesde > 0 && !FIN_DE_FRASE.matcher(String.valueOf(dictado.charAt(fraseDesde - 1))).matches()) {
			fraseDesde--;
		}
		int fraseHasta = fin;
		while (fraseHasta < dictado.length() && !FIN_DE_FRASE.matcher(String.valueOf(dictado.charAt(fraseHasta))).matches()) {
			fraseHasta++;
		}
		String frase = dictado.substring(fraseDesde, fraseHasta);
		int desplazamiento = fraseDesde;
		if (NegacionDeCondiciones.noAplica(frase)) {
			return List.of(tramo);
		}
		// Se analiza la frase entera ("no tiene diabetes, hipertension ni asma" puede llegar en dos tramos) y
		// se toman las condiciones nombradas dentro del tramo.
		List<NegacionDeCondiciones.Negada> negadas = NegacionDeCondiciones.en(frase).stream()
				.filter(n -> desplazamiento + n.fin() > inicio && desplazamiento + n.fin() <= fin)
				.toList();
		if (negadas.isEmpty()) {
			return List.of(tramo);
		}
		List<String> resto = new ArrayList<>();
		int desde = inicio;
		for (NegacionDeCondiciones.Grupo g : NegacionDeCondiciones.agrupar(frase, negadas)) {
			int grupoDesde = desplazamiento + g.inicio();
			int grupoHasta = desplazamiento + g.fin();
			String negacion = dictado.substring(grupoDesde, grupoHasta).strip();
			g.codigos().forEach(c -> condicionesNegadas.putIfAbsent(c, ItemDeFicha.condicionNegada(c, negacion)));
			agregarSiTieneContenido(dictado.substring(desde, Math.max(desde, Math.min(fin, grupoDesde))), resto);
			desde = Math.max(desde, Math.min(fin, grupoHasta));
		}
		agregarSiTieneContenido(dictado.substring(desde, fin), resto);
		return resto;
	}

	private static void agregarSiTieneContenido(String parte, List<String> resto) {
		String limpia = sinConectoresEnLosBordes(parte);
		if (NegacionDeCondiciones.tieneContenido(limpia)) {
			resto.add(limpia);
		}
	}

	/** Recorta puntuacion, espacios y conectores ("y", "pero") de los bordes de un pedazo de tramo. */
	private static String sinConectoresEnLosBordes(String parte) {
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(parte);
		int primera = 0;
		int ultima = unidades.size() - 1;
		while (primera <= ultima && CoberturaDeLaFicha.CONECTORES.contains(unidades.get(primera).palabra())) {
			primera++;
		}
		while (ultima >= primera && CoberturaDeLaFicha.CONECTORES.contains(unidades.get(ultima).palabra())) {
			ultima--;
		}
		return primera > ultima ? "" : parte.substring(unidades.get(primera).inicio(), unidades.get(ultima).fin());
	}

	// ------------------------------------------------------------------ cita y valor

	private record Valido(ItemDeFicha item, boolean fueraDeCatalogo) {
	}

	/** La frase (hasta el punto, el punto y coma o el salto de linea) donde esta una cita. */
	private record Frase(String texto, List<String> palabras) {
	}

	private static Frase fraseDe(String dictado, List<TextoDeDictado.Unidad> unidades, int[] rango) {
		int primera = rango[0];
		int ultima = rango[1] - 1;
		while (primera > 0 && !FIN_DE_FRASE.matcher(
				dictado.substring(unidades.get(primera - 1).fin(), unidades.get(primera).inicio())).find()) {
			primera--;
		}
		while (ultima + 1 < unidades.size() && !FIN_DE_FRASE.matcher(
				dictado.substring(unidades.get(ultima).fin(), unidades.get(ultima + 1).inicio())).find()) {
			ultima++;
		}
		return new Frase(dictado.substring(unidades.get(primera).inicio(), unidades.get(ultima).fin()),
				TextoDeDictado.palabras(unidades.subList(primera, ultima + 1)));
	}

	/** Anota por que se descarta un item (solo en DEBUG) y devuelve {@code null}. */
	private static Valido descartar(ItemDeFicha item, String motivo) {
		if (log.isDebugEnabled()) {
			log.debug("Item descartado: campo={} tipo={} motivo={} valor=\"{}\" cita=\"{}\"", item.campo(), item.tipo(),
					motivo, item.valor(), item.cita());
		}
		return null;
	}

	private static void anotar(ItemDeFicha item, String motivo) {
		descartar(item, motivo);
	}

	/**
	 * El item con su valor canonico, o {@code null} si la cita o el valor no salen del dictado.
	 *
	 * @param frase la frase del dictado que contiene la cita, o {@code null} si la cita no esta en el dictado
	 */
	private static Valido validar(ItemDeFicha item, Frase frase, int anioActual) {
		if (frase == null) {
			return descartar(item, "la cita no esta en el dictado");
		}
		String valor = item.valor() == null ? "" : item.valor().strip();
		if (valor.isEmpty()) {
			return descartar(item, "valor vacio");
		}
		String citaPlana = item.cita();
		switch (item.campo()) {
			case PESO -> {
				BigDecimal peso = decimal(valor, CatalogoDeLaFicha.PESO_MIN, CatalogoDeLaFicha.PESO_MAX);
				if (peso == null) {
					return descartar(item, "peso fuera de rango o con mas de un decimal");
				}
				return numerosDe(citaPlana).contains(numero(peso))
						? solo(item, CampoDeFicha.PESO, numero(peso)) : descartar(item, "la cita no dice ese peso");
			}
			case ALTURA -> {
				BigDecimal altura = decimal(valor, CatalogoDeLaFicha.ALTURA_MIN, CatalogoDeLaFicha.ALTURA_MAX);
				if (altura == null) {
					return descartar(item, "altura fuera de rango o con mas de un decimal");
				}
				return alturasDe(citaPlana).stream().anyMatch(a -> a.compareTo(altura) == 0)
						? solo(item, CampoDeFicha.ALTURA, numero(altura)) : descartar(item, "la cita no dice esa altura");
			}
			case ACTIVIDAD -> {
				String nivel = TextoDeDictado.sinTildes(valor).toUpperCase(Locale.ROOT);
				return CatalogoDeLaFicha.NIVELES.contains(nivel) ? solo(item, CampoDeFicha.ACTIVIDAD, nivel)
						: descartar(item, "nivel de actividad fuera del catalogo");
			}
			case CONDICION -> {
				String condicion = condicionDelCatalogo(valor);
				if (condicion == null) {
					return new Valido(solo(item, CampoDeFicha.CONDICION, valor).item(), true);
				}
				// Un codigo de la lista solo vale si la cita nombra esa condicion ("infarto" no es cardiopatia).
				return citaNombra(condicion, citaPlana) ? solo(item, CampoDeFicha.CONDICION, condicion)
						: descartar(item, "la cita no nombra la condicion " + condicion);
			}
			case DETALLE_ACTIVIDAD -> {
				if (valor.length() > CatalogoDeLaFicha.DETALLE_MAX) {
					return descartar(item, "detalle de mas de 120 caracteres");
				}
				if (!valorSaleDeLaFrase(valor, frase)) {
					return descartar(item, "palabras del valor que la frase no dice");
				}
				Integer veces = vecesPorSemana(item);
				return new Valido(new ItemDeFicha(CampoDeFicha.DETALLE_ACTIVIDAD, null, valorDelDetalle(valor, citaPlana, veces),
						null, null, citaPlana.strip(), OrigenDeItemDeFicha.MODELO, veces), false);
			}
			case ANTECEDENTE -> {
				String tipo = TextoDeDictado.sinTildes(item.tipo() == null ? "" : item.tipo().strip())
						.toUpperCase(Locale.ROOT);
				if (!CatalogoDeLaFicha.TIPOS.contains(tipo)) {
					return descartar(item, "tipo de antecedente fuera del catalogo");
				}
				if (!valorSaleDeLaFrase(valor, frase)) {
					return descartar(item, "palabras del valor que la frase no dice");
				}
				String zona = item.zona() != null && ControlDelDictado.estaDicho(item.zona(), citaPlana)
						? item.zona().strip() : null;
				if (item.zona() != null && zona == null) {
					anotar(item, "zona que la cita no dice (se quita)");
				}
				Integer anio = item.anio() != null && item.anio() >= CatalogoDeLaFicha.ANIO_MIN
						&& item.anio() <= anioActual && anioDicho(citaPlana, item.anio(), anioActual)
						? item.anio() : null;
				if (item.anio() != null && anio == null) {
					anotar(item, "anio fuera de rango o que la cita no dice (se quita)");
				}
				return new Valido(new ItemDeFicha(CampoDeFicha.ANTECEDENTE, tipo, valor, anio, zona, citaPlana.strip(),
						OrigenDeItemDeFicha.MODELO), false);
			}
			case OCUPACION, OTRA_CONDICION, OBSERVACION -> {
				return valorSaleDeLaFrase(valor, frase) ? solo(item, item.campo(), valor)
						: descartar(item, "palabras del valor que la frase no dice");
			}
		}
		return null;
	}

	/**
	 * Si un texto sale de su frase: <b>todas</b> sus palabras con contenido estan en la frase, por la raiz
	 * de cuatro letras para que "cesarea" case con "cesareas". Las palabras genericas de tipo o procedimiento
	 * ("operacion", "cirugia", "lesion", "toma", "dosis") no se exigen, y algunas tienen otra forma de decirse
	 * ("tabaquismo" es "fumando"). El modelo suele agregar palabras de su cosecha ("despues de un infarto"):
	 * eso no es lo dicho.
	 */
	private static boolean valorSaleDeLaFrase(String valor, Frase frase) {
		if (ControlDelDictado.esRelleno(valor)) {
			return false;
		}
		boolean exigio = false;
		for (String palabra : TextoDeDictado.palabras(TextoDeDictado.unidades(valor))) {
			if (!ControlDelDictado.esPalabraConContenido(palabra) || CatalogoDeLaFicha.esGenerica(palabra)) {
				continue;
			}
			exigio = true;
			List<String> raices = CatalogoDeLaFicha.raicesEquivalentes(palabra)
					.orElse(List.of(palabra.substring(0, Math.min(RAIZ_DE_VALOR, palabra.length()))));
			if (frase.palabras().stream().noneMatch(c -> raices.stream().anyMatch(c::startsWith))) {
				return false;
			}
		}
		// Un valor solo de palabras genericas ("se opero") tiene que decirse como esta.
		return exigio || ControlDelDictado.estaDicho(valor, frase.texto());
	}

	/** Si la cita contiene una raiz de las palabras con las que se nombra la condicion. */
	private static boolean citaNombra(String condicion, String cita) {
		String plano = TextoDeDictado.sinTildes(cita);
		List<String> raices = CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.containsKey(condicion)
				? CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.get(condicion)
				: CatalogoDeLaFicha.RAICES_DE_TIPICAS.getOrDefault(condicion, List.of());
		return raices.stream().anyMatch(plano::contains);
	}

	/**
	 * Si la cita dice ese anio: en cifras, en letras ("dos mil quince"), partido por el transcriptor
	 * ("20-25") o con dos cifras ("en el veintitres", "en el 98": 20xx, o 19xx si 20xx todavia no llego).
	 */
	private static boolean anioDicho(String cita, int anio, int anioActual) {
		if (numerosDe(cita).contains(String.valueOf(anio))) {
			return true;
		}
		String plano = TextoDeDictado.sinTildes(TextoDeDictado.conNumerosEnCifras(cita));
		Matcher partido = ANIO_PARTIDO.matcher(plano);
		while (partido.find()) {
			if (Integer.parseInt(partido.group(1) + partido.group(2)) == anio) {
				return true;
			}
		}
		Matcher corto = ANIO_DE_DOS_CIFRAS.matcher(plano);
		while (corto.find()) {
			int dos = Integer.parseInt(corto.group(1));
			if ((2000 + dos <= anioActual ? 2000 + dos : 1900 + dos) == anio) {
				return true;
			}
		}
		return false;
	}

	/**
	 * La frecuencia del detalle de la actividad, solo si la cita la dice ({@link #frecuenciasDe}) y esta
	 * entre 1 y 7. Si el modelo la puso y la cita no la dice, se quita (el item queda). Si el modelo no la
	 * puso, o puso otra, y la cita dice una sola, va la de la cita. Con dos frecuencias distintas en la
	 * cita, solo vale la que eligio el modelo de entre ellas.
	 */
	private static Integer vecesPorSemana(ItemDeFicha item) {
		Set<Integer> dichas = new LinkedHashSet<>();
		for (int veces : frecuenciasDe(item.cita())) {
			if (veces >= VECES_POR_SEMANA_MIN && veces <= VECES_POR_SEMANA_MAX) {
				dichas.add(veces);
			}
			else {
				anotar(item, "frecuencia dicha fuera de 1 a 7: " + veces + " (se quita)");
			}
		}
		Integer propuesta = item.vecesPorSemana();
		if (propuesta != null && dichas.contains(propuesta)) {
			return propuesta;
		}
		if (propuesta != null) {
			anotar(item, "vecesPorSemana " + propuesta + " que la cita no dice (se quita)");
		}
		if (dichas.size() == 1) {
			return dichas.iterator().next();
		}
		return null;
	}

	/**
	 * Las veces por semana que dice un texto, en el orden en que aparecen y sin filtrar el rango: un numero
	 * (en cifras o en letras) seguido de "vez" o "veces" y "por semana", "a la semana", "x semana", "en la
	 * semana" o "semanal"; de un rango ("dos o tres veces") el menor, para no exagerar. Y las frases de valor
	 * fijo: "un par de veces por semana" (2), "dia por medio" (3), "de lunes a viernes" (5) y "todos los
	 * dias" (7). "Tres horas" no es una frecuencia.
	 */
	static List<Integer> frecuenciasDe(String texto) {
		if (texto == null || texto.isBlank()) {
			return List.of();
		}
		String plano = TextoDeDictado.sinTildes(TextoDeDictado.conNumerosEnCifras(texto)).replaceAll("\\s+", " ");
		Map<Integer, Integer> porPosicion = new TreeMap<>();
		Matcher m = VECES_POR_SEMANA.matcher(plano);
		while (m.find()) {
			int veces = Integer.parseInt(m.group(1));
			if (m.group(2) != null) {
				veces = Math.min(veces, Integer.parseInt(m.group(2)));
			}
			porPosicion.put(m.start(), veces);
		}
		FRECUENCIAS_FIJAS.forEach((patron, veces) -> {
			Matcher fija = patron.matcher(plano);
			while (fija.find()) {
				porPosicion.put(fija.start(), veces);
			}
		});
		return List.copyOf(porPosicion.values());
	}

	/** Un item sin tipo, anio ni zona, que solo el antecedente usa. */
	private static Valido solo(ItemDeFicha item, CampoDeFicha campo, String valor) {
		return new Valido(new ItemDeFicha(campo, null, valor, null, null, item.cita().strip(),
				OrigenDeItemDeFicha.MODELO), false);
	}

	/** El codigo de la lista o el nombre de la condicion tipica, o {@code null} si no esta. */
	private static String condicionDelCatalogo(String valor) {
		String buscado = TextoDeDictado.sinTildes(valor).strip();
		for (String codigo : CatalogoDeLaFicha.CONDICIONES_CON_CODIGO) {
			if (codigo.toLowerCase(Locale.ROOT).equals(buscado)) {
				return codigo;
			}
		}
		for (String tipica : CatalogoDeLaFicha.CONDICIONES_TIPICAS) {
			if (TextoDeDictado.sinTildes(tipica).equals(buscado)) {
				return tipica;
			}
		}
		return null;
	}

	/** Un numero de a lo sumo un decimal dentro de {@code [minimo, maximo]}, o {@code null}. */
	private static BigDecimal decimal(String valor, int minimo, int maximo) {
		Matcher m = NUMERO_CON_UNIDAD.matcher(valor.strip().toLowerCase(Locale.ROOT));
		if (!m.matches()) {
			return null;
		}
		BigDecimal numero = new BigDecimal(m.group(1) + (m.group(2) == null ? "" : "." + m.group(2)));
		if (numero.stripTrailingZeros().scale() > CatalogoDeLaFicha.DECIMALES_MAX
				|| numero.compareTo(BigDecimal.valueOf(minimo)) < 0 || numero.compareTo(BigDecimal.valueOf(maximo)) > 0) {
			return null;
		}
		return numero;
	}

	private static String numero(BigDecimal valor) {
		return valor.stripTrailingZeros().toPlainString();
	}

	/** Los numeros que dice un texto, con "setenta y dos" como 72 y "82,5" como 82.5. */
	private static Set<String> numerosDe(String texto) {
		Set<String> numeros = new HashSet<>();
		String convertido = TextoDeDictado.conNumerosEnCifras(texto);
		Matcher m = NUMERO.matcher(convertido);
		while (m.find()) {
			numeros.add(numero(new BigDecimal(m.group(1) + (m.group(2) == null ? "" : "." + m.group(2)))));
		}
		// "setenta y dos kilos y medio" son 72,5.
		Matcher medio = Y_MEDIO.matcher(TextoDeDictado.sinTildes(convertido));
		while (medio.find()) {
			numeros.add(numero(new BigDecimal(medio.group(1)).add(new BigDecimal("0.5"))));
		}
		return numeros;
	}

	/**
	 * Las alturas, en cm, que dice un texto: "184", "1,84", "1 metro 84" y "uno ochenta y cuatro" son 184;
	 * es la misma cuenta que {@code alturaDe} del front.
	 */
	private static List<BigDecimal> alturasDe(String texto) {
		String t = UN_METRO.matcher(TextoDeDictado.conNumerosEnCifras(texto).toLowerCase(Locale.ROOT)).replaceAll("1");
		List<BigDecimal> alturas = new ArrayList<>();
		// "un metro y medio" son 150 cm.
		if (METRO_Y_MEDIO.matcher(t).find()) {
			return List.of(BigDecimal.valueOf(150));
		}
		Matcher m = ALTURA.matcher(t);
		while (m.find()) {
			BigDecimal valor = new BigDecimal(m.group(1) + (m.group(2) == null ? "" : "." + m.group(2)));
			if (valor.compareTo(BigDecimal.valueOf(3)) < 0) {
				valor = m.group(3) != null && m.group(2) == null
						? valor.multiply(BigDecimal.valueOf(100)).add(new BigDecimal(m.group(3)))
						: valor.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP);
			}
			alturas.add(valor);
		}
		return alturas;
	}

	// ------------------------------------------------------------------ negacion

	/**
	 * Si un negador aparece antes del valor, en la misma frase de la cita. La coma, el punto y demas
	 * cortan la frase: en "no, el peso son 82" el "no" contesta a lo anterior y no niega el peso.
	 */
	static boolean negado(ItemDeFicha item) {
		String t = TextoDeDictado.sinTildes(TextoDeDictado.conNumerosEnCifras(item.cita()));
		if (item.campo() == CampoDeFicha.ACTIVIDAD && "SEDENTARIO".equals(item.valor())) {
			t = SEDENTARISMO_DICHO.matcher(t).replaceAll("sedentario");
		}
		t = CORTE_DE_FRASE.matcher(t).replaceAll(" | ");
		List<String> palabras = Arrays.asList(NO_ALFANUMERICO_NI_CORTE.matcher(t).replaceAll(" ").strip().split("\\s+"));
		int posicion = posicionDelValor(item, palabras);
		for (int i = posicion - 1; i >= 0 && !palabras.get(i).equals("|"); i--) {
			if (NEGADORES.contains(palabras.get(i))) {
				return true;
			}
		}
		return false;
	}

	/** Donde empieza el valor en la cita; si no se lo encuentra, al final: cualquier negador de la frase vale. */
	private static int posicionDelValor(ItemDeFicha item, List<String> palabras) {
		int primera = palabras.size();
		if (item.campo() == CampoDeFicha.PESO || item.campo() == CampoDeFicha.ALTURA) {
			for (int i = 0; i < palabras.size(); i++) {
				if (palabras.get(i).chars().allMatch(Character::isDigit)) {
					return i;
				}
			}
			return primera;
		}
		for (String del : TextoDeDictado.sinTildes(item.valor()).split("[^a-z0-9]+")) {
			if (del.length() < LARGO_DE_PALABRA_CON_CONTENIDO) {
				continue;
			}
			String raiz = del.substring(0, Math.min(RAIZ, del.length()));
			for (int i = 0; i < palabras.size() && i < primera; i++) {
				if (palabras.get(i).startsWith(raiz)) {
					primera = i;
				}
			}
		}
		return primera;
	}

	// ------------------------------------------------------------------ duplicados y citas compartidas

	/**
	 * Un item que paso el control, con los tramos del dictado ({@code [inicio, fin)} en palabras) que dice:
	 * uno, salvo el detalle de la actividad unido de varios ({@link #unirDetalles}).
	 */
	private record Aceptado(ItemDeFicha item, int orden, List<int[]> tramos) {

		int inicio() {
			return tramos.get(0)[0];
		}
	}

	/**
	 * Un item valido que no sale, y el que salio en su lugar ({@code null} si ninguno). Su cita no cuenta
	 * como cubierta y vuelve a observaciones por cobertura, salvo que el ganador ya la diga entera (el mismo
	 * dato con la misma cita): asi ningun descarte se lleva lo dicho.
	 */
	private record Perdido(Aceptado perdedor, Aceptado ganador) {
	}

	/** Si las palabras con contenido (y los numeros) de {@code cita} estan todas en {@code otra}. */
	private static boolean dichoEn(String cita, String otra) {
		Set<String> enOtra = new HashSet<>(TextoDeDictado.palabras(TextoDeDictado.unidades(otra)));
		return TextoDeDictado.palabras(TextoDeDictado.unidades(cita)).stream()
				.filter(p -> ControlDelDictado.esPalabraConContenido(p) || p.chars().allMatch(Character::isDigit))
				.allMatch(enOtra::contains);
	}

	/** Misma descripcion normalizada en el mismo campo y tipo: se queda el primero. */
	private static List<Aceptado> sinDuplicados(List<Aceptado> validos, List<Perdido> perdidos) {
		Map<String, Aceptado> vistos = new LinkedHashMap<>();
		for (Aceptado a : validos) {
			ItemDeFicha i = a.item();
			String clave = i.campo() + "|" + i.tipo() + "|" + TextoDeDictado.normalizar(i.valor()) + "|" + i.anio();
			Aceptado previo = vistos.putIfAbsent(clave, a);
			if (previo != null) {
				anotar(i, "duplicado de otro item del mismo dictado");
				perdidos.add(new Perdido(a, previo));
			}
		}
		return new ArrayList<>(vistos.values());
	}

	/**
	 * Une los detalles de la actividad en uno: el detalle es un solo campo y se pueden dictar varias
	 * actividades ("camina todos los dias y los martes va a gimnasia"). El valor son las actividades en el
	 * orden dictado, separadas por coma; la cita, el tramo del dictado de la primera a la ultima. Las veces
	 * por semana son las de la que las tenga; si varias las tienen y no coinciden, no van, y cada frecuencia
	 * queda en el valor como se dijo ("camina todos los dias, gimnasia martes y jueves"). Lo que no entra en
	 * el largo maximo no se une: su cita no queda cubierta y vuelve a observaciones.
	 */
	private static List<Aceptado> unirDetalles(List<Aceptado> validos, String dictado,
			List<TextoDeDictado.Unidad> unidades, Map<Aceptado, Aceptado> unidoEn) {
		List<Aceptado> detalles = validos.stream().filter(a -> a.item().campo() == CampoDeFicha.DETALLE_ACTIVIDAD)
				.sorted(Comparator.comparingInt(Aceptado::inicio)).toList();
		if (detalles.size() < 2) {
			return validos;
		}
		Set<Integer> frecuencias = new LinkedHashSet<>();
		detalles.stream().map(a -> a.item().vecesPorSemana()).filter(v -> v != null).forEach(frecuencias::add);
		boolean frecuenciasEnElValor = frecuencias.size() > 1;
		List<Aceptado> unidos = new ArrayList<>();
		StringBuilder valor = new StringBuilder();
		for (Aceptado d : detalles) {
			String parte = d.item().valor().strip();
			if (frecuenciasEnElValor && d.item().vecesPorSemana() != null) {
				// Las veces por semana no van: cada actividad lleva su frecuencia como se dijo.
				String conFrecuencia = valorDelDetalle(parte, d.item().cita(), null);
				if (frecuenciasDe(conFrecuencia).contains(d.item().vecesPorSemana())) {
					parte = conFrecuencia;
				}
			}
			if (!valor.isEmpty()) {
				parte = conMinusculaInicial(parte);
			}
			String junto = valor.isEmpty() ? parte : valor + ", " + parte;
			if (junto.length() > CatalogoDeLaFicha.DETALLE_MAX) {
				anotar(d.item(), "el detalle unido pasaria los 120 caracteres: su cita vuelve por cobertura");
				continue;
			}
			valor.setLength(0);
			valor.append(junto);
			unidos.add(d);
		}
		if (unidos.isEmpty()) {
			// Solo si la primera con su frecuencia no entra: va sola, como la dio el modelo.
			unidos.add(detalles.get(0));
			valor.append(detalles.get(0).item().valor().strip());
		}
		List<int[]> tramos = unidos.stream().flatMap(a -> a.tramos().stream()).sorted(Comparator.comparingInt(t -> t[0]))
				.toList();
		int desde = tramos.get(0)[0];
		int hasta = tramos.stream().mapToInt(t -> t[1]).max().orElseThrow();
		String cita = unidos.size() == 1 ? unidos.get(0).item().cita()
				: dictado.substring(unidades.get(desde).inicio(), unidades.get(hasta - 1).fin());
		Integer veces = unidos.size() == 1 ? unidos.get(0).item().vecesPorSemana()
				: frecuenciasEnElValor || frecuencias.isEmpty() ? null : frecuencias.iterator().next();
		Aceptado unido = new Aceptado(new ItemDeFicha(CampoDeFicha.DETALLE_ACTIVIDAD, null, valor.toString(), null,
				null, cita, OrigenDeItemDeFicha.MODELO, veces),
				unidos.stream().mapToInt(Aceptado::orden).min().orElseThrow(), tramos);
		unidos.forEach(a -> unidoEn.put(a, unido));
		List<Aceptado> resultado = new ArrayList<>();
		boolean puesto = false;
		for (Aceptado a : validos) {
			if (a.item().campo() != CampoDeFicha.DETALLE_ACTIVIDAD) {
				resultado.add(a);
			}
			else if (!puesto) {
				resultado.add(unido);
				puesto = true;
			}
		}
		return resultado;
	}

	/**
	 * El tramo mas corto de la cita, tal cual se dijo, que dice esa frecuencia y ninguna otra
	 * ({@link #frecuenciasDe}): "todos los días" de "camina cuarenta minutos todos los días", "dos o tres
	 * veces por semana" (2) entero. {@code null} si no la dice.
	 */
	private static int[] frecuenciaDicha(String cita, int veces) {
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(cita);
		for (int largo = 1; largo <= unidades.size(); largo++) {
			for (int i = 0; i + largo <= unidades.size(); i++) {
				int desde = unidades.get(i).inicio();
				int hasta = unidades.get(i + largo - 1).fin();
				if (frecuenciasDe(cita.substring(desde, hasta)).equals(List.of(veces))) {
					return new int[] {desde, hasta};
				}
			}
		}
		return null;
	}

	/** Muletillas que no van en un valor, esten donde esten. */
	private static final Set<String> MULETILLAS = Set.of("eh", "ehh", "em", "mm", "mmm");
	private static final Pattern COMAS_REPETIDAS = Pattern.compile("\\s*,(?:\\s*,)+\\s*");
	private static final Pattern ESPACIO_ANTES_DE_COMA = Pattern.compile("\\s+,");

	/**
	 * El valor del detalle de la actividad: la cita entera, salvo la frecuencia que paso a
	 * {@code vecesPorSemana}. Asi no se pierde nada de lo dicho que el modelo dejo afuera del valor ("los
	 * fines de semana", "a la mañana", "cuarenta minutos"): "camina cuarenta minutos todos los días" con 7
	 * es "Camina cuarenta minutos"; "juega al rugby los fines de semana", sin veces, es la cita. Sin
	 * conectores ni muletillas en los bordes, sin muletillas en el medio y con mayuscula inicial. Si lo que
	 * queda no tiene contenido o pasa el largo maximo, va el valor del modelo.
	 */
	static String valorDelDetalle(String valorDelModelo, String cita, Integer veces) {
		String texto = cita.strip();
		if (veces != null) {
			int[] frecuencia = frecuenciaDicha(texto, veces);
			if (frecuencia != null) {
				texto = texto.substring(0, frecuencia[0]) + " " + texto.substring(frecuencia[1]);
			}
		}
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(texto);
		int primera = 0;
		int ultima = unidades.size() - 1;
		while (primera <= ultima && (CoberturaDeLaFicha.CONECTORES.contains(unidades.get(primera).palabra())
				|| CoberturaDeLaFicha.RELLENO.contains(unidades.get(primera).palabra()))) {
			primera++;
		}
		while (ultima >= primera && (CoberturaDeLaFicha.CONECTORES.contains(unidades.get(ultima).palabra())
				|| CoberturaDeLaFicha.RELLENO.contains(unidades.get(ultima).palabra()))) {
			ultima--;
		}
		if (primera > ultima) {
			return valorDelModelo;
		}
		StringBuilder limpio = new StringBuilder();
		int desde = unidades.get(primera).inicio();
		for (int i = primera; i <= ultima; i++) {
			TextoDeDictado.Unidad u = unidades.get(i);
			if (MULETILLAS.contains(u.palabra())) {
				limpio.append(texto, desde, u.inicio());
				desde = u.fin();
			}
		}
		limpio.append(texto, desde, unidades.get(ultima).fin());
		String resultado = ESPACIO_ANTES_DE_COMA.matcher(COMAS_REPETIDAS.matcher(limpio).replaceAll(", "))
				.replaceAll(",").replaceAll("\\s+", " ").strip();
		while (resultado.startsWith(",")) {
			resultado = resultado.substring(1).strip();
		}
		if (resultado.isEmpty() || resultado.length() > CatalogoDeLaFicha.DETALLE_MAX
				|| !NegacionDeCondiciones.tieneContenido(resultado)) {
			return valorDelModelo;
		}
		return Character.toUpperCase(resultado.charAt(0)) + resultado.substring(1);
	}

	/** "Camina" pasa a "camina" para ir despues de una coma; una sigla ("ACV") queda como esta. */
	private static String conMinusculaInicial(String texto) {
		if (texto.length() > 1 && Character.isUpperCase(texto.charAt(1))) {
			return texto;
		}
		return texto.isEmpty() ? texto : Character.toLowerCase(texto.charAt(0)) + texto.substring(1);
	}

	// ------------------------------------------------------------------ correcciones del que dicta

	/** Campos donde un valor dicho y corregido en el acto ("pesa 80, no, perdon, 82") se descarta. */
	private static final Set<CampoDeFicha> CORREGIBLES = EnumSet.of(CampoDeFicha.PESO, CampoDeFicha.ALTURA,
			CampoDeFicha.OCUPACION, CampoDeFicha.ACTIVIDAD);
	/** Las palabras con que el que dicta corrige lo que acaba de decir. "No" solo cuenta seguido de una coma. */
	private static final Set<String> MARCAS_DE_CORRECCION = Set.of("perdon", "corrijo", "digo");
	/** Lo que separa un tramo de otro en una frase: el corregido termina en la marca o en una coma. */
	private static final Pattern SEPARADOR_DE_TRAMO = Pattern.compile("[,.;:!?\\n]");
	/** Lo que no puede haber entre la marca y el valor que corrige: "perdon, antes de eso:" cambia de tema. */
	private static final Pattern CAMBIO_DE_TEMA = Pattern.compile("[.;:!?\\n]");
	/** Hasta cuantas palabras despues de la marca puede empezar la cita del valor nuevo ("el peso son 82"). */
	private static final int HUECO_HASTA_EL_VALOR = 3;
	/** El largo maximo del tramo corregido: un numero con su verbo y unidad, o una palabra o dos. */
	private static final int LARGO_DE_NUMERO_CORREGIDO = 6;
	private static final int LARGO_DE_TEXTO_CORREGIDO = 3;
	private static final int CONTENIDO_DE_TEXTO_CORREGIDO = 2;

	/** Una corrida de marcas de correccion ("no, perdon,"), {@code [inicio, fin)} en unidades del dictado. */
	private record Marca(int inicio, int fin) {
	}

	/**
	 * Los tramos del dictado ({@code [inicio, fin)} en palabras) que el que dicta corrigio en el acto: el
	 * valor dicho antes de una marca de correccion ("no, perdón", "perdón", "mejor dicho", "corrijo",
	 * "digo", o "no," seguido de otro valor), con la marca, cuando lo que sigue a la marca es la cita de un
	 * item que sale, de un campo de un solo valor, y el tramo corregido dice un valor de ese mismo campo: un
	 * peso o una altura en rango, o un texto corto (la ocupacion, el nivel). Lo que no cumple todo eso
	 * vuelve por cobertura, como cualquier otro descarte.
	 */
	private static List<int[]> corregidos(String dictado, List<TextoDeDictado.Unidad> unidades, List<Aceptado> salen) {
		List<int[]> corregidos = new ArrayList<>();
		for (Marca marca : marcas(dictado, unidades)) {
			for (Aceptado ganador : salen) {
				if (!CORREGIBLES.contains(ganador.item().campo())) {
					continue;
				}
				int[] tramo = ganador.tramos().get(0);
				if (tramo[0] < marca.inicio() || tramo[0] > marca.fin() + HUECO_HASTA_EL_VALOR || tramo[1] <= marca.fin()
						|| (tramo[0] > marca.fin() && CAMBIO_DE_TEMA.matcher(
								dictado.substring(unidades.get(marca.fin() - 1).fin(), unidades.get(tramo[0]).inicio())).find())) {
					continue;
				}
				// El corregido va de la marca hacia atras hasta el separador anterior; la coma que lo separa de la
				// marca ("pesa 80, no") no cuenta, el punto si.
				int desde = marca.inicio();
				if (desde == 0 || CAMBIO_DE_TEMA.matcher(hueco(dictado, unidades, desde)).find()) {
					continue;
				}
				desde--;
				while (desde > 0 && !separaTramos(dictado, unidades, desde)) {
					desde--;
				}
				int inicioDelCorregido = desde;
				int[] corregido = {inicioDelCorregido, marca.fin()};
				String texto = dictado.substring(unidades.get(inicioDelCorregido).inicio(),
						unidades.get(marca.inicio() - 1).fin());
				boolean deOtroCampo = salen.stream().anyMatch(a -> a.item().campo() != ganador.item().campo()
						&& a.tramos().stream().anyMatch(t -> t[0] < marca.inicio() && inicioDelCorregido < t[1]));
				if (!deOtroCampo && diceUnValorDe(ganador.item().campo(), texto)) {
					corregidos.add(corregido);
				}
			}
		}
		return corregidos;
	}

	/** Si entre la unidad {@code i - 1} y la {@code i} hay un separador; la coma de "1,70" no lo es. */
	private static boolean separaTramos(String dictado, List<TextoDeDictado.Unidad> unidades, int i) {
		String hueco = hueco(dictado, unidades, i);
		boolean decimal = (hueco.equals(",") || hueco.equals("."))
				&& unidades.get(i - 1).palabra().chars().allMatch(Character::isDigit)
				&& unidades.get(i).palabra().chars().allMatch(Character::isDigit);
		return !decimal && SEPARADOR_DE_TRAMO.matcher(hueco).find();
	}

	/** El texto entre la unidad {@code i - 1} y la {@code i}: espacios y puntuacion. */
	private static String hueco(String dictado, List<TextoDeDictado.Unidad> unidades, int i) {
		return dictado.substring(unidades.get(i - 1).fin(), unidades.get(i).inicio());
	}

	/**
	 * Las corridas de marcas de correccion del dictado: "perdón", "corrijo", "digo", "mejor dicho", y "no"
	 * cuando lo sigue una coma u otra marca ("no, perdón"); "no tiene" no corrige nada.
	 */
	private static List<Marca> marcas(String dictado, List<TextoDeDictado.Unidad> unidades) {
		List<Marca> marcas = new ArrayList<>();
		int i = 0;
		while (i < unidades.size()) {
			int fin = i;
			while (true) {
				int largo = largoDeMarca(dictado, unidades, fin);
				if (largo == 0) {
					break;
				}
				fin += largo;
			}
			if (fin > i) {
				marcas.add(new Marca(i, fin));
				i = fin;
			}
			else {
				i++;
			}
		}
		return marcas;
	}

	/** Cuantas unidades ocupa la marca que empieza en {@code i}, o 0 si no hay. */
	private static int largoDeMarca(String dictado, List<TextoDeDictado.Unidad> unidades, int i) {
		if (i >= unidades.size()) {
			return 0;
		}
		String palabra = unidades.get(i).palabra();
		if (MARCAS_DE_CORRECCION.contains(palabra)) {
			return 1;
		}
		if (palabra.equals("mejor") && i + 1 < unidades.size() && unidades.get(i + 1).palabra().equals("dicho")) {
			return 2;
		}
		if (palabra.equals("no") && i + 1 < unidades.size() && (hueco(dictado, unidades, i + 1).contains(",")
				|| largoDeMarca(dictado, unidades, i + 1) > 0)) {
			return 1;
		}
		return 0;
	}

	/** Si el tramo corregido dice un valor del campo: un numero en rango, o un texto corto. */
	private static boolean diceUnValorDe(CampoDeFicha campo, String texto) {
		List<String> palabras = TextoDeDictado.palabras(TextoDeDictado.unidades(texto));
		return switch (campo) {
			case PESO -> palabras.size() <= LARGO_DE_NUMERO_CORREGIDO && numerosDe(texto).stream()
					.map(BigDecimal::new)
					.anyMatch(n -> n.compareTo(BigDecimal.valueOf(CatalogoDeLaFicha.PESO_MIN)) >= 0
							&& n.compareTo(BigDecimal.valueOf(CatalogoDeLaFicha.PESO_MAX)) <= 0);
			case ALTURA -> palabras.size() <= LARGO_DE_NUMERO_CORREGIDO && alturasDe(texto).stream()
					.anyMatch(n -> n.compareTo(BigDecimal.valueOf(CatalogoDeLaFicha.ALTURA_MIN)) >= 0
							&& n.compareTo(BigDecimal.valueOf(CatalogoDeLaFicha.ALTURA_MAX)) <= 0);
			default -> palabras.size() <= LARGO_DE_TEXTO_CORREGIDO && palabras.stream()
					.filter(ControlDelDictado::esPalabraConContenido).count() <= CONTENIDO_DE_TEXTO_CORREGIDO;
		};
	}

	private static boolean dentroDeAlguno(int[] tramo, List<int[]> tramos) {
		return tramos.stream().anyMatch(t -> t[0] <= tramo[0] && tramo[1] <= t[1]);
	}

	/**
	 * Para el test de propiedad: los tramos que la salida da por corregidos, con el texto tal cual se
	 * dijo. Ubica las citas de lo que salio del modelo y aplica la misma regla que {@link #controlar}.
	 */
	static List<String> corregidosEn(String dictado, List<ItemDeFicha> salida) {
		List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);
		List<String> palabras = TextoDeDictado.palabras(unidades);
		List<int[]> usados = new ArrayList<>();
		List<Aceptado> salen = new ArrayList<>();
		for (ItemDeFicha item : salida) {
			List<String> cita = TextoDeDictado.palabras(TextoDeDictado.unidades(item.cita()));
			int[] rango = item.origen() != OrigenDeItemDeFicha.MODELO || cita.isEmpty() ? null : rango(palabras, cita, usados);
			if (rango != null) {
				usados.add(rango);
				salen.add(new Aceptado(item, salen.size(), List.of(rango)));
			}
		}
		return corregidos(dictado, unidades, salen).stream()
				.map(t -> dictado.substring(unidades.get(t[0]).inicio(), unidades.get(t[1] - 1).fin()))
				.toList();
	}

	/** En un campo de un solo valor queda el ultimo dicho: "peso 80, no, son 82" carga 82. */
	private static List<Aceptado> ultimoDeCadaCampo(List<Aceptado> validos, List<Perdido> perdidos) {
		Map<CampoDeFicha, Aceptado> ultimos = new LinkedHashMap<>();
		for (Aceptado a : validos) {
			if (DE_UN_SOLO_VALOR.contains(a.item().campo())) {
				ultimos.merge(a.item().campo(), a, (viejo, nuevo) -> nuevo.inicio() >= viejo.inicio() ? nuevo : viejo);
			}
		}
		return validos.stream()
				.filter(a -> {
					boolean queda = !DE_UN_SOLO_VALOR.contains(a.item().campo()) || ultimos.get(a.item().campo()) == a;
					if (!queda) {
						anotar(a.item(), "corregido por un valor dicho despues en el mismo campo");
						perdidos.add(new Perdido(a, ultimos.get(a.item().campo())));
					}
					return queda;
				})
				.toList();
	}

	/**
	 * Recorre de mayor a menor prioridad y se queda con cada item que no pisa la cita de uno ya
	 * elegido. Lo que pierde (salvo una observacion, que ya esta dicha en el ganador) se suma a
	 * {@code sinUbicar} con su cita, para que no se pierda. En {@code salen} quedan los que salen con su
	 * cita entera (los elegidos y los que van a observaciones), para la cobertura.
	 */
	private static List<Aceptado> unaCitaUnDato(List<Aceptado> candidatos, List<String> dictado,
			List<ItemDeFicha> sinUbicar, Set<Aceptado> salen) {
		List<Aceptado> ordenados = candidatos.stream()
				.sorted(Comparator.comparingInt((Aceptado a) -> PRIORIDAD.indexOf(a.item().campo()))
						.thenComparingInt(Aceptado::orden))
				.toList();
		List<Aceptado> firmes = new ArrayList<>();
		for (Aceptado a : ordenados) {
			if (firmes.stream().noneMatch(f -> comparten(a, f, dictado))) {
				firmes.add(a);
				salen.add(a);
			}
			else if (a.item().campo() != CampoDeFicha.OBSERVACION) {
				anotar(a.item(), "comparte cita con un campo de mayor prioridad: va a observaciones");
				sinUbicar.add(ItemDeFicha.observacion(a.item().cita(), OrigenDeItemDeFicha.SIN_UBICAR));
				salen.add(a);
			}
			// La observacion que pierde no cubre nada: lo que dice de mas que el ganador vuelve por cobertura.
		}
		return firmes;
	}

	/** Si dos items de campos distintos usan un mismo pedazo del dictado; la actividad y su detalle, no. */
	private static boolean comparten(Aceptado a, Aceptado b, List<String> dictado) {
		CampoDeFicha ca = a.item().campo();
		CampoDeFicha cb = b.item().campo();
		if (ca == cb || (EnumSet.of(CampoDeFicha.ACTIVIDAD, CampoDeFicha.DETALLE_ACTIVIDAD).containsAll(List.of(ca, cb)))) {
			return false;
		}
		for (int[] ta : a.tramos()) {
			for (int[] tb : b.tramos()) {
				int desde = Math.max(ta[0], tb[0]);
				int hasta = Math.min(ta[1], tb[1]);
				if (dictado.subList(Math.min(desde, hasta), hasta).stream()
						.anyMatch(p -> p.length() >= LARGO_DE_PALABRA_CON_CONTENIDO || p.chars().allMatch(Character::isDigit))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * {@code [inicio, fin)} de la cita en las palabras del dictado: la primera ocurrencia que no pise la de
	 * una cita ya aceptada (si la misma frase se dijo dos veces, cada item toma la suya) y, si todas estan
	 * usadas, la primera. {@code null} si la cita no esta en el dictado.
	 */
	private static int[] rango(List<String> dictado, List<String> cita, List<int[]> usados) {
		int[] primera = null;
		for (int i = 0; i + cita.size() <= dictado.size(); i++) {
			if (!dictado.subList(i, i + cita.size()).equals(cita)) {
				continue;
			}
			int[] candidato = {i, i + cita.size()};
			if (primera == null) {
				primera = candidato;
			}
			boolean usada = usados.stream().anyMatch(u -> u[0] < candidato[1] && candidato[0] < u[1]);
			if (!usada) {
				return candidato;
			}
		}
		return primera;
	}
}
