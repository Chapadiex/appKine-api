package com.akine.encounter.domain.evolucion;

import com.akine.encounter.domain.ProximaConducta;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion.Punto;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion.SerieDeMedicion;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Adjunto;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Autorizacion;
import com.akine.encounter.domain.evolucion.DatosDeLectura.SesionAmpliada;
import com.akine.encounter.domain.evolucion.DatosDeLectura.TurnoAgendado;
import com.akine.encounter.domain.evolucion.DatosDeLectura.VersionDelPlan;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Definicion;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Plan;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Sesion;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Turno;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.CambioDelDolor;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ClaveParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.DesdeLaUltimaSesion;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.Estado;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.EventoDelPlan;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.Hueco;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.LecturaDeMedida;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.MedidaAtrasada;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * La lectura del caso para la pestana Evolucion del paciente: cambio del dolor (D5), huecos,
 * eventos del plan, lectura de cada medida, "Para hoy" (D6) y "Desde la ultima sesion".
 *
 * <p>Funcion pura, como {@link ReglasDeEvolucion}: sin Spring, sin reloj ni repositorios. Recibe
 * lo leido, el analisis de M31 ya hecho y "hoy" en la zona de la sede. Los textos solo describen:
 * ninguno indica conducta.
 */
public final class ReglasDeLectura {

	/** Sesiones con EVA por debajo de las cuales el cambio del dolor no se lee. */
	static final int MINIMO_PARA_EL_CAMBIO = 4;
	private static final int SESIONES_INICIALES = 2;
	private static final int SESIONES_FINALES = 3;
	private static final BigDecimal BASAL_BAJO = BigDecimal.TWO;
	private static final int DIAS_DE_HUECO = 14;
	private static final int MOTIVO_MAXIMO = 60;
	private static final int AUTORIZACIONES_POCAS = 3;
	private static final int SESIONES_SIN_MEDIR_PARA_REEVALUAR = 5;
	/** Las actividades del caso se leen como medidas de funcion de 0 a 10 que mejoran al subir. */
	static final String GRUPO_DE_ACTIVIDAD = "FUNCION";
	static final String UNIDAD_DE_ACTIVIDAD = "/10";
	static final BigDecimal MINIMO_DE_ACTIVIDAD = BigDecimal.ZERO;
	static final BigDecimal MAXIMO_DE_ACTIVIDAD = BigDecimal.TEN;
	private static final String SIN_LADO = "NO_APLICA";
	private static final DateTimeFormatter DIA_Y_MES = DateTimeFormatter.ofPattern("dd/MM");
	private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

	private ReglasDeLectura() {
	}

	@SuppressWarnings("java:S107")
	public static LecturaDelCaso leer(
			DatosDelCaso datos,
			DatosDeLectura extra,
			AnalisisDeEvolucion analisis,
			UmbralesDeEvolucion umbrales,
			LocalDate hoy) {

		List<Sesion> sesiones = datos.sesiones();
		List<Sesion> presentes = sesiones.stream().filter(Sesion::presente).toList();
		Long habitual = profesionalHabitual(presentes.isEmpty() ? sesiones : presentes, extra);

		List<SesionLeida> leidas = sesiones.stream().map(s -> sesionLeida(s, extra, habitual)).toList();
		List<Integer> evas = presentes.stream().map(Sesion::dolorEva).filter(Objects::nonNull).toList();
		List<LecturaDeMedida> medidas = analisis.indicadores().mediciones().stream()
				.map(serie -> lecturaDeMedida(serie, datos.definiciones().get(serie.definicionId()), presentes,
						meta(extra.metas(), serie)))
				.toList();

		List<ZonaYLado> zonasDeLasSesiones = sesiones.stream()
				.map(s -> new ZonaYLado(s.dolorZona(), lateralidad(s, extra)))
				.toList();
		DatosDeLectura.ZonaDelCaso zonaDelCaso = extra.zonaDelCaso();
		boolean conZona = zonaDelCaso != null && zonaDelCaso.zona() != null;

		return new LecturaDelCaso(
				conZona ? rotuloDeZona(zonaDelCaso.zona(), zonaDelCaso.lateralidad()) : problema(zonasDeLasSesiones),
				leidas,
				cambioDelDolor(evas, umbrales),
				huecos(presentes),
				eventosDelPlan(extra.versionesDelPlan()),
				medidas,
				datos.casoActivo() ? paraHoy(datos, extra, presentes, evas, medidas, hoy) : List.of(),
				desdeLaUltimaSesion(datos, extra, leidas, medidas, habitual, hoy),
				conZona ? zonaDelCaso.zona() : null,
				conZona ? conLado(zonaDelCaso.lateralidad()) : ladoDelProblema(zonasDeLasSesiones),
				actividades(extra.actividades(), sesiones, presentes));
	}

	// =================================================================================
	// Problema
	// =================================================================================

	/** La zona del dolor de una sesion y su lado ({@code IZQUIERDA}, {@code DERECHA}, ...). */
	public record ZonaYLado(String zona, String lateralidad) {
	}

	/**
	 * La zona y el lado mas frecuentes, como se leen: "Rodilla derecha". Empate: la mas reciente.
	 * Si la zona ya nombra el lado, no se repite.
	 *
	 * @param sesiones de la mas vieja a la mas nueva
	 * @return {@code null} si ninguna sesion tiene zona
	 */
	public static String problema(List<ZonaYLado> sesiones) {
		Map<String, Integer> veces = new HashMap<>();
		Map<String, Integer> ultimaVez = new HashMap<>();
		for (int i = 0; i < sesiones.size(); i++) {
			String rotulo = rotulo(sesiones.get(i).zona(), sesiones.get(i).lateralidad());
			if (rotulo != null) {
				veces.merge(rotulo, 1, Integer::sum);
				ultimaVez.put(rotulo, i);
			}
		}
		return veces.keySet().stream()
				.max(Comparator.<String>comparingInt(veces::get).thenComparingInt(ultimaVez::get))
				.orElse(null);
	}

	/** "rodilla" y DERECHA: "Rodilla derecha". {@code null} sin zona. */
	public static String rotulo(String zona, String lateralidad) {
		if (zona == null || zona.isBlank()) {
			return null;
		}
		String texto = zona.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
		String lado = lado(lateralidad);
		if (lado != null && !nombraElLado(texto)) {
			texto = texto + " " + lado;
		}
		return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
	}

	private static boolean nombraElLado(String zona) {
		return zona.contains("izq") || zona.contains("derech") || zona.contains("bilateral")
				|| zona.contains("ambos") || zona.contains("ambas");
	}

	private static String lado(String lateralidad) {
		if (lateralidad == null) {
			return null;
		}
		return switch (lateralidad) {
			case "IZQUIERDA" -> "izquierda";
			case "DERECHA" -> "derecha";
			case "BILATERAL" -> "bilateral";
			default -> null;
		};
	}

	/**
	 * La zona del caso como se lee: "Rodilla derecha", "Hombro izquierdo", "Columna lumbar". Las
	 * zonas sin lado (las axiales) no lo repiten aunque venga.
	 *
	 * @param zona        nombre de {@code ZonaCorporal}
	 * @param lateralidad nombre de {@code LadoDelCaso} o {@code null}
	 * @return {@code null} sin zona
	 */
	public static String rotuloDeZona(String zona, String lateralidad) {
		if (zona == null || zona.isBlank()) {
			return null;
		}
		NombreDeZona nombre = NombreDeZona.de(zona);
		String lado = nombre.admiteLado() ? lado(lateralidad) : null;
		if (lado == null) {
			return nombre.texto();
		}
		if (nombre.masculino() && !lado.equals("bilateral")) {
			lado = lado.substring(0, lado.length() - 1) + "o";
		}
		return nombre.texto() + " " + lado;
	}

	/** Como se nombra cada zona del caso, si admite lado y su genero para concordar el lado. */
	private record NombreDeZona(String texto, boolean admiteLado, boolean masculino) {

		static NombreDeZona de(String zona) {
			return switch (zona) {
				case "CABEZA_ATM" -> new NombreDeZona("Cabeza y ATM", false, false);
				case "CERVICAL" -> new NombreDeZona("Columna cervical", false, false);
				case "DORSAL" -> new NombreDeZona("Columna dorsal", false, false);
				case "LUMBAR" -> new NombreDeZona("Columna lumbar", false, false);
				case "SACRO_COXIS" -> new NombreDeZona("Sacro y coxis", false, true);
				case "TORAX" -> new NombreDeZona("Tórax", false, true);
				case "ABDOMEN_PELVIS" -> new NombreDeZona("Abdomen y pelvis", false, true);
				case "HOMBRO" -> new NombreDeZona("Hombro", true, true);
				case "BRAZO" -> new NombreDeZona("Brazo", true, true);
				case "CODO" -> new NombreDeZona("Codo", true, true);
				case "ANTEBRAZO" -> new NombreDeZona("Antebrazo", true, true);
				case "MUNECA_MANO" -> new NombreDeZona("Muñeca y mano", true, false);
				case "CADERA" -> new NombreDeZona("Cadera", true, false);
				case "MUSLO" -> new NombreDeZona("Muslo", true, true);
				case "RODILLA" -> new NombreDeZona("Rodilla", true, false);
				case "PIERNA" -> new NombreDeZona("Pierna", true, false);
				case "TOBILLO_PIE" -> new NombreDeZona("Tobillo y pie", true, true);
				case "HEMICUERPO" -> new NombreDeZona("Hemicuerpo", true, true);
				case "GENERAL" -> new NombreDeZona("General", false, false);
				case "OTRA" -> new NombreDeZona("Otra zona", true, false);
				default -> {
					String texto = zona.replace('_', ' ').toLowerCase(Locale.ROOT);
					yield new NombreDeZona(Character.toUpperCase(texto.charAt(0)) + texto.substring(1), true, false);
				}
			};
		}
	}

	/** El lado tal cual, salvo {@code NO_APLICA} o vacio, que no son un lado. */
	private static String conLado(String lateralidad) {
		return lateralidad == null || lateralidad.isBlank() || SIN_LADO.equals(lateralidad) ? null : lateralidad;
	}

	/**
	 * El lado mas frecuente entre las sesiones que tienen zona, sin {@code NO_APLICA}. Empate: el
	 * que aparece primero.
	 */
	public static String ladoDelProblema(List<ZonaYLado> sesiones) {
		Map<String, Integer> veces = new LinkedHashMap<>();
		for (ZonaYLado sesion : sesiones) {
			String lado = conLado(sesion.lateralidad());
			if (sesion.zona() != null && !sesion.zona().isBlank() && lado != null) {
				veces.merge(lado, 1, Integer::sum);
			}
		}
		String elegido = null;
		int maximo = 0;
		for (Map.Entry<String, Integer> entrada : veces.entrySet()) {
			if (entrada.getValue() > maximo) {
				elegido = entrada.getKey();
				maximo = entrada.getValue();
			}
		}
		return elegido;
	}

	private static String lateralidad(Sesion sesion, DatosDeLectura extra) {
		SesionAmpliada ampliada = extra.porSesion().get(sesion.sesionId());
		return ampliada == null ? null : ampliada.lateralidad();
	}

	// =================================================================================
	// Sesiones
	// =================================================================================

	/** El profesional con mas sesiones; empate: el que atendio primero. */
	private static Long profesionalHabitual(List<Sesion> sesiones, DatosDeLectura extra) {
		Map<Long, Integer> veces = new LinkedHashMap<>();
		for (Sesion sesion : sesiones) {
			Long profesional = profesional(sesion, extra);
			if (profesional != null) {
				veces.merge(profesional, 1, Integer::sum);
			}
		}
		Long habitual = null;
		int maximo = 0;
		for (Map.Entry<Long, Integer> entrada : veces.entrySet()) {
			if (entrada.getValue() > maximo) {
				habitual = entrada.getKey();
				maximo = entrada.getValue();
			}
		}
		return habitual;
	}

	private static Long profesional(Sesion sesion, DatosDeLectura extra) {
		SesionAmpliada ampliada = extra.porSesion().get(sesion.sesionId());
		return ampliada == null ? null : ampliada.profesionalMembershipId();
	}

	private static SesionLeida sesionLeida(Sesion sesion, DatosDeLectura extra, Long habitual) {
		SesionAmpliada ampliada = extra.porSesion().get(sesion.sesionId());
		Long profesional = ampliada == null ? null : ampliada.profesionalMembershipId();
		Set<Long> practicas = new LinkedHashSet<>();
		for (DatosDelCaso.Tratamiento tratamiento : sesion.tratamientos()) {
			if (tratamiento.practicaId() != null) {
				practicas.add(tratamiento.practicaId());
			}
		}
		return new SesionLeida(
				sesion.sesionId(),
				ampliada == null ? null : ampliada.numero(),
				sesion.fecha(),
				sesion.presente(),
				sesion.dolorEva(),
				rotulo(sesion.dolorZona(), ampliada == null ? null : ampliada.lateralidad()),
				sesion.evolucion() == null ? null : sesion.evolucion().name(),
				sesion.tolerancia() == null ? null : sesion.tolerancia().name(),
				List.copyOf(practicas),
				profesional,
				profesional == null ? null : extra.profesionales().get(profesional),
				profesional != null && habitual != null && !profesional.equals(habitual));
	}

	// =================================================================================
	// Cambio del dolor (D5)
	// =================================================================================

	/**
	 * D5: el promedio de las dos primeras sesiones con EVA contra el de las tres ultimas, sin
	 * solaparse. Con menos de cuatro no se lee; con un basal de 2 o menos no hay de donde bajar.
	 *
	 * @param evas EVA de las sesiones presentes que la tienen, en orden
	 */
	public static CambioDelDolor cambioDelDolor(List<Integer> evas, UmbralesDeEvolucion umbrales) {
		int n = evas.size();
		Integer primero = n == 0 ? null : evas.getFirst();
		Integer ultimo = n == 0 ? null : evas.getLast();
		BigDecimal cambio = BigDecimal.valueOf(umbrales.dolorCambioRelevante());
		BigDecimal inicial = n < SESIONES_INICIALES ? null : promedio(evas.subList(0, SESIONES_INICIALES));
		BigDecimal referencia = inicial == null ? null : inicial.subtract(cambio);
		if (n < MINIMO_PARA_EL_CAMBIO) {
			return new CambioDelDolor(Estado.POCOS_DATOS, n, inicial, null, primero, ultimo, referencia,
					"Pocos datos todavía (" + sesiones(n) + ")");
		}
		int finales = Math.min(SESIONES_FINALES, n - SESIONES_INICIALES);
		BigDecimal fin = promedio(evas.subList(n - finales, n));
		String deA = "de " + numero(inicial) + " a " + numero(fin);
		if (inicial.compareTo(BASAL_BAJO) <= 0) {
			return new CambioDelDolor(Estado.EMPEZO_BAJO, n, inicial, fin, primero, ultimo, referencia,
					"Empezó con dolor bajo (" + deA + ")");
		}
		BigDecimal baja = inicial.subtract(fin);
		BigDecimal porcentaje = BigDecimal.valueOf(umbrales.dolorCambioRelevantePorcentaje());
		Estado estado;
		String texto;
		if (esImportante(baja, inicial, cambio, porcentaje)) {
			estado = Estado.MEJORA_IMPORTANTE;
			texto = "Mejora importante (" + deA + ")";
		} else if (esImportante(baja.negate(), inicial, cambio, porcentaje)) {
			estado = Estado.EMPEORA;
			texto = "Empeora (" + deA + ")";
		} else if (baja.signum() > 0) {
			estado = Estado.MEJORA;
			texto = "Mejora, sin llegar a la referencia (" + deA + ")";
		} else {
			estado = Estado.SIN_CAMBIO;
			texto = "Sin cambio importante (" + deA + ")";
		}
		return new CambioDelDolor(estado, n, inicial, fin, primero, ultimo, referencia, texto);
	}

	/** {@code delta} llega a los puntos y al porcentaje del valor inicial. */
	private static boolean esImportante(
			BigDecimal delta, BigDecimal inicial, BigDecimal puntos, BigDecimal porcentaje) {
		return delta.compareTo(puntos) >= 0
				&& delta.multiply(BigDecimal.valueOf(100)).compareTo(inicial.multiply(porcentaje)) >= 0;
	}

	private static BigDecimal promedio(List<Integer> valores) {
		int suma = valores.stream().mapToInt(Integer::intValue).sum();
		return BigDecimal.valueOf(suma).divide(BigDecimal.valueOf(valores.size()), 1, RoundingMode.HALF_UP)
				.stripTrailingZeros();
	}

	// =================================================================================
	// Huecos y eventos del plan
	// =================================================================================

	/** Tramos de 14 dias o mas entre dos sesiones presentes consecutivas. */
	public static List<Hueco> huecos(List<Sesion> presentes) {
		List<Hueco> huecos = new ArrayList<>();
		for (int i = 1; i < presentes.size(); i++) {
			LocalDate desde = presentes.get(i - 1).fecha();
			LocalDate hasta = presentes.get(i).fecha();
			int dias = (int) ChronoUnit.DAYS.between(desde, hasta);
			if (dias >= DIAS_DE_HUECO) {
				huecos.add(new Hueco(desde, hasta, dias, "Sin sesiones: " + duracion(dias)));
			}
		}
		return huecos;
	}

	/** En semanas si esta a un dia de una semana justa ("3 semanas"); si no, en dias ("16 días"). */
	static String duracion(int dias) {
		int resto = dias % 7;
		if (resto <= 1 || resto == 6) {
			int semanas = Math.round(dias / 7f);
			return semanas == 1 ? "1 semana" : semanas + " semanas";
		}
		return dias + " días";
	}

	public static List<EventoDelPlan> eventosDelPlan(List<VersionDelPlan> versiones) {
		return versiones.stream()
				.map(v -> new EventoDelPlan(v.numero(), v.fecha(), v.frecuenciaSemanal(), v.duracionSemanas(),
						"Plan v" + v.numero() + textoDeVersion(v)))
				.toList();
	}

	private static String textoDeVersion(VersionDelPlan version) {
		if (version.numero() >= 2 && version.motivo() != null && !version.motivo().isBlank()) {
			return ": " + recortar(version.motivo().strip(), MOTIVO_MAXIMO);
		}
		List<String> partes = new ArrayList<>();
		if (version.frecuenciaSemanal() != null) {
			partes.add(version.frecuenciaSemanal() + " por semana");
		}
		if (version.duracionSemanas() != null) {
			partes.add(version.duracionSemanas() == 1 ? "1 semana" : version.duracionSemanas() + " semanas");
		}
		return partes.isEmpty() ? "" : ": " + String.join(", ", partes);
	}

	private static String recortar(String texto, int maximo) {
		return texto.length() <= maximo ? texto : texto.substring(0, maximo - 1).stripTrailing() + "…";
	}

	// =================================================================================
	// Medidas
	// =================================================================================

	/**
	 * La lectura de una serie: con un punto no se lee; si no, ultimo contra primero segun el sentido
	 * de mejora. Sin sentido declarado solo se dice si cambio.
	 */
	static LecturaDeMedida lecturaDeMedida(SerieDeMedicion serie, Definicion definicion, List<Sesion> presentes) {
		return lecturaDeMedida(serie, definicion, presentes, null);
	}

	/**
	 * Lo mismo, con la meta del caso. Con {@code cambioImportante} declarado en la definicion, una
	 * mejora que llega a esa diferencia es {@code MEJORA_IMPORTANTE}.
	 */
	static LecturaDeMedida lecturaDeMedida(
			SerieDeMedicion serie, Definicion definicion, List<Sesion> presentes, LecturaDelCaso.MetaDeMedida meta) {
		BigDecimal cambioImportante = definicion == null ? null : definicion.cambioImportante();
		List<Punto> puntos = serie.serie().puntos();
		Punto primero = puntos.getFirst();
		Punto ultimo = puntos.getLast();
		int despues = 0;
		for (int i = presentes.size() - 1; i >= 0 && presentes.get(i).sesionId() != ultimo.sesionId(); i--) {
			despues++;
		}
		Estado estado;
		String texto;
		if (puntos.size() < 2) {
			estado = Estado.POCOS_DATOS;
			texto = "Una sola toma";
		} else if (serie.unidadesDifieren()) {
			estado = Estado.POCOS_DATOS;
			texto = "La unidad cambió entre tomas";
		} else {
			BigDecimal diferencia = ultimo.valor().subtract(primero.valor());
			String deA = " (" + numero(primero.valor()) + " → " + numero(ultimo.valor())
					+ conUnidad(serie.unidad()) + ")";
			String mejora = serie.mejoraCuando();
			if (diferencia.signum() == 0) {
				estado = Estado.SIN_CAMBIO;
				texto = "Sin cambio" + deA;
			} else if (mejora == null) {
				estado = Estado.SIN_CAMBIO;
				texto = "Cambió" + deA;
			} else if (("SUBE".equals(mejora)) == (diferencia.signum() > 0)) {
				boolean esImportante = cambioImportante != null && cambioImportante.signum() > 0
						&& diferencia.abs().compareTo(cambioImportante) >= 0;
				estado = esImportante ? Estado.MEJORA_IMPORTANTE : Estado.MEJORA;
				texto = (esImportante ? "Mejora importante" : "Mejora") + deA;
			} else {
				estado = Estado.EMPEORA;
				texto = "Empeora" + deA;
			}
		}
		return new LecturaDeMedida(
				serie.definicionId(),
				serie.lateralidad(),
				serie.nombre(),
				definicion == null ? null : definicion.minimo(),
				definicion == null ? null : definicion.maximo(),
				primero.fecha(),
				ultimo.fecha(),
				despues,
				estado,
				texto,
				definicion == null ? null : definicion.grupo(),
				cambioImportante,
				meta);
	}

	/** "grados" va separado del numero; "/10" va pegado. */
	private static String conUnidad(String unidad) {
		if (unidad == null || unidad.isBlank()) {
			return "";
		}
		return unidad.startsWith("/") ? unidad : " " + unidad;
	}

	/** La meta viva para la definicion y el lado de la serie. */
	static LecturaDelCaso.MetaDeMedida meta(List<DatosDeLectura.Meta> metas, SerieDeMedicion serie) {
		String lado = serie.lateralidad() == null ? SIN_LADO : serie.lateralidad();
		return metas.stream()
				.filter(m -> m.definicionId() == serie.definicionId())
				.filter(m -> lado.equals(m.lateralidad() == null ? SIN_LADO : m.lateralidad()))
				.findFirst()
				.map(m -> new LecturaDelCaso.MetaDeMedida(m.valor(), m.fechaObjetivo()))
				.orElse(null);
	}

	// =================================================================================
	// Actividades del caso
	// =================================================================================

	/**
	 * Cada actividad con al menos un valor en las sesiones leidas, como una medida de funcion de 0 a
	 * 10 que mejora cuando sube. Por orden de la actividad.
	 *
	 * @param sesiones las sesiones cerradas leidas, en orden
	 */
	static List<LecturaDelCaso.ActividadLeida> actividades(
			List<DatosDeLectura.Actividad> actividades, List<Sesion> sesiones, List<Sesion> presentes) {
		Definicion definicion = new Definicion(MINIMO_DE_ACTIVIDAD, MAXIMO_DE_ACTIVIDAD, "SUBE",
				GRUPO_DE_ACTIVIDAD, null);
		List<LecturaDelCaso.ActividadLeida> leidas = new ArrayList<>();
		for (DatosDeLectura.Actividad actividad : actividades.stream()
				.sorted(Comparator.comparingInt(DatosDeLectura.Actividad::orden)
						.thenComparingLong(DatosDeLectura.Actividad::actividadId))
				.toList()) {
			List<Punto> puntos = new ArrayList<>();
			for (Sesion sesion : sesiones) {
				Integer valor = actividad.valores().get(sesion.sesionId());
				if (valor != null) {
					puntos.add(new Punto(sesion.sesionId(), sesion.fecha(), BigDecimal.valueOf(valor), null));
				}
			}
			if (puntos.isEmpty()) {
				continue;
			}
			BigDecimal primero = puntos.getFirst().valor();
			BigDecimal ultimo = puntos.getLast().valor();
			AnalisisDeEvolucion.Serie serie = new AnalisisDeEvolucion.Serie(puntos, primero, ultimo,
					ultimo.subtract(primero));
			SerieDeMedicion comoMedida = new SerieDeMedicion(actividad.actividadId(), null, actividad.nombre(),
					UNIDAD_DE_ACTIVIDAD, SIN_LADO, "SUBE", false, serie);
			leidas.add(new LecturaDelCaso.ActividadLeida(actividad.actividadId(), actividad.nombre(),
					actividad.orden(), serie, lecturaDeMedida(comoMedida, definicion, presentes, null)));
		}
		return leidas;
	}

	// =================================================================================
	// Para hoy (D6)
	// =================================================================================

	@SuppressWarnings("java:S107")
	static List<ItemParaHoy> paraHoy(
			DatosDelCaso datos,
			DatosDeLectura extra,
			List<Sesion> presentes,
			List<Integer> evas,
			List<LecturaDeMedida> medidas,
			LocalDate hoy) {

		List<ItemParaHoy> items = new ArrayList<>();
		if (evas.size() >= 2) {
			List<Integer> ultimas = evas.subList(Math.max(0, evas.size() - SESIONES_FINALES), evas.size());
			int desde = ultimas.getFirst();
			int hasta = ultimas.getLast();
			String texto = desde == hasta
					? "Dolor igual en " + ultimas.size() + " sesiones (" + hasta + ")"
					: "Dolor " + (hasta < desde ? "↓" : "↑") + " en " + ultimas.size() + " sesiones ("
							+ desde + " → " + hasta + ")";
			items.add(new ItemParaHoy(ClaveParaHoy.DOLOR.name(), texto, false, hasta, desde, null, false));
		}

		Plan plan = datos.plan();
		boolean planActivo = plan != null && plan.activo();
		int enElPlan = 0;
		if (planActivo) {
			enElPlan = (int) presentes.stream()
					.filter(s -> plan.activadoEl() == null || !s.fecha().isBefore(plan.activadoEl()))
					.count();
			Integer total = extra.sesionesPlanificadas();
			items.add(new ItemParaHoy(ClaveParaHoy.SESION_DEL_PLAN.name(), total == null || total == 0
					? "Sesión " + enElPlan + " del plan"
					: "Sesión " + enElPlan + " de " + total + " del plan", false, enElPlan,
					total == null || total == 0 ? null : total, null, false));
		} else {
			items.add(new ItemParaHoy(ClaveParaHoy.SESION_DEL_PLAN.name(), "Sin plan activo", true));
		}

		for (Autorizacion autorizacion : extra.autorizaciones()) {
			if (autorizacion.saldo() == null) {
				continue;
			}
			int saldo = autorizacion.saldo();
			items.add(new ItemParaHoy(ClaveParaHoy.AUTORIZACIONES.name(), textoDeAutorizacion(autorizacion.nombre(),
					saldo), saldo <= AUTORIZACIONES_POCAS, Math.max(saldo, 0), null, null, false));
		}

		if (hayQueReevaluar(plan, planActivo, enElPlan, extra.sesionesPlanificadas(), presentes, medidas, hoy)) {
			items.add(new ItemParaHoy(ClaveParaHoy.REEVALUAR.name(), "Reevaluar hoy", true));
		}

		extra.turnos().stream()
				.filter(t -> hoy.equals(t.fecha()) && !"CANCELADO".equals(t.estado()) && !"AUSENTE".equals(t.estado()))
				.min(Comparator.comparing(TurnoAgendado::hora, Comparator.nullsLast(Comparator.naturalOrder())))
				.ifPresent(t -> items.add(new ItemParaHoy(ClaveParaHoy.TURNO_HOY.name(), textoDelTurno(t), false,
						null, null, t.hora(), t.conElActor())));
		return items;
	}

	/**
	 * D6, sin columna nueva: la ultima proxima conducta fue REEVALUA, el plan llego a su cantidad
	 * de sesiones o a su duracion, o una medida no se toma hace mas de 5 sesiones.
	 */
	@SuppressWarnings("java:S107")
	private static boolean hayQueReevaluar(
			Plan plan,
			boolean planActivo,
			int enElPlan,
			Integer planificadas,
			List<Sesion> presentes,
			List<LecturaDeMedida> medidas,
			LocalDate hoy) {

		if (!presentes.isEmpty() && presentes.getLast().proximaConducta() == ProximaConducta.REEVALUA) {
			return true;
		}
		if (planActivo) {
			if (planificadas != null && planificadas > 0 && enElPlan >= planificadas) {
				return true;
			}
			if (plan.duracionSemanas() != null && plan.activadoEl() != null
					&& !hoy.isBefore(plan.activadoEl().plusWeeks(plan.duracionSemanas()))) {
				return true;
			}
		}
		return medidas.stream().anyMatch(m -> m.sesionesDesdeUltima() > SESIONES_SIN_MEDIR_PARA_REEVALUAR);
	}

	/**
	 * Con el nombre de la cobertura: "OSDE: quedan 2 autorizadas". Sin nombre: "Quedan 2 sesiones
	 * autorizadas", "Queda 1 sesión autorizada", "Sin sesiones autorizadas restantes".
	 */
	static String textoDeAutorizacion(String nombre, int saldo) {
		if (nombre == null || nombre.isBlank()) {
			return saldo <= 0 ? "Sin sesiones autorizadas restantes"
					: saldo == 1 ? "Queda 1 sesión autorizada"
					: "Quedan " + saldo + " sesiones autorizadas";
		}
		String cobertura = nombre.strip();
		return saldo <= 0 ? cobertura + ": sin autorizaciones restantes"
				: saldo == 1 ? cobertura + ": queda 1 autorizada"
				: cobertura + ": quedan " + saldo + " autorizadas";
	}

	private static String textoDelTurno(TurnoAgendado turno) {
		StringBuilder texto = new StringBuilder("Turno hoy");
		if (turno.hora() != null) {
			texto.append(' ').append(turno.hora().format(HORA));
		}
		if (turno.conElActor()) {
			texto.append(" con vos");
		} else if (turno.profesionalNombre() != null) {
			texto.append(" con ").append(turno.profesionalNombre());
		}
		return texto.toString();
	}

	// =================================================================================
	// Desde la ultima sesion
	// =================================================================================

	@SuppressWarnings("java:S107")
	static DesdeLaUltimaSesion desdeLaUltimaSesion(
			DatosDelCaso datos,
			DatosDeLectura extra,
			List<SesionLeida> leidas,
			List<LecturaDeMedida> medidas,
			Long habitual,
			LocalDate hoy) {

		if (datos.sesiones().isEmpty()) {
			return null;
		}
		int indice = datos.sesiones().size() - 1;
		for (int i = datos.sesiones().size() - 1; i >= 0; i--) {
			if (datos.sesiones().get(i).presente()) {
				indice = i;
				break;
			}
		}
		Sesion ultima = datos.sesiones().get(indice);
		SesionLeida leida = leidas.get(indice);
		SesionAmpliada ampliada = extra.porSesion().get(ultima.sesionId());

		List<String> quedoDicho = new ArrayList<>();
		if (ultima.proximaConducta() != null) {
			quedoDicho.add("Próxima conducta: " + conducta(ultima.proximaConducta()));
		}
		if (ampliada != null && ampliada.indicaciones() != null && !ampliada.indicaciones().isBlank()) {
			quedoDicho.add("Indicaciones: " + ampliada.indicaciones().strip());
		}
		if (ampliada != null && ampliada.notaDeCierre() != null && !ampliada.notaDeCierre().isBlank()) {
			quedoDicho.add("Nota: " + ampliada.notaDeCierre().strip());
		}

		List<String> cambios = new ArrayList<>();
		extra.adjuntos().stream()
				.filter(a -> ultima.cerradaEn() == null || a.subidoEn().isAfter(ultima.cerradaEn()))
				.sorted(Comparator.comparing(Adjunto::subidoEn))
				.forEach(a -> cambios.add(a.fecha().format(DIA_Y_MES) + " · Adjunto nuevo: "
						+ (a.titulo() == null || a.titulo().isBlank() ? "sin título" : a.titulo().strip())
						+ (a.declarado() ? ", declarado por el paciente" : "")));
		int inasistencias = inasistenciasDespues(datos, ultima, hoy);
		cambios.add(inasistencias == 0 ? "Sin inasistencias desde la última sesión"
				: inasistencias == 1 ? "1 inasistencia desde la última sesión"
				: inasistencias + " inasistencias desde la última sesión");

		List<MedidaAtrasada> atrasadas = medidas.stream()
				.filter(m -> m.sesionesDesdeUltima() >= 1)
				.map(m -> new MedidaAtrasada(nombreConLado(m), m.ultimaFecha(), m.sesionesDesdeUltima()))
				.toList();

		return new DesdeLaUltimaSesion(
				ultima.sesionId(),
				ultima.fecha(),
				leida.profesionalNombre(),
				leida.reemplazo(),
				leida.reemplazo() ? extra.profesionales().get(habitual) : null,
				quedoDicho,
				cambios,
				atrasadas,
				medidas.size() - atrasadas.size());
	}

	/**
	 * Turnos ausentes, cancelados por el paciente y sesiones ausentes despues de la ultima sesion,
	 * hasta hoy. Una sesion ausente de un turno ya contado no se cuenta otra vez.
	 */
	private static int inasistenciasDespues(DatosDelCaso datos, Sesion ultima, LocalDate hoy) {
		int cuenta = 0;
		Set<Long> turnosContados = new java.util.HashSet<>();
		for (Turno turno : datos.turnos()) {
			if (!turno.fecha().isAfter(ultima.fecha()) || turno.fecha().isAfter(hoy)) {
				continue;
			}
			boolean falta = "AUSENTE".equals(turno.estado())
					|| "CANCELADO".equals(turno.estado()) && "PACIENTE".equals(turno.origenCancelacion());
			if (falta) {
				cuenta++;
				turnosContados.add(turno.turnoId());
			}
		}
		for (Sesion sesion : datos.sesiones()) {
			if (!sesion.presente() && sesion.fecha().isAfter(ultima.fecha())
					&& (sesion.turnoId() == null || !turnosContados.contains(sesion.turnoId()))) {
				cuenta++;
			}
		}
		return cuenta;
	}

	private static String conducta(ProximaConducta conducta) {
		return switch (conducta) {
			case CONTINUA -> "continúa";
			case ALTA -> "alta";
			case DERIVA -> "deriva";
			case REEVALUA -> "reevalúa";
		};
	}

	private static String nombreConLado(LecturaDeMedida medida) {
		String lado = lado(medida.lateralidad());
		return lado == null || lado.equals("bilateral") ? medida.nombre() : medida.nombre() + " " + lado;
	}

	// =================================================================================
	// Auxiliares
	// =================================================================================

	private static String sesiones(int n) {
		return n == 1 ? "1 sesión" : n + " sesiones";
	}

	/** Un numero como se escribe en castellano: "6,5", "7". */
	static String numero(BigDecimal valor) {
		return valor.stripTrailingZeros().toPlainString().replace('.', ',');
	}
}
