package com.akine.encounter.domain.evolucion;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * El resumen de todos los casos de una persona y la comparacion de dos episodios (pestana
 * Evolucion del paciente).
 *
 * <p>Funcion pura: sin Spring, sin reloj ni repositorios. Las series se alinean por numero de
 * sesion presente (1, 2, 3...), no por fecha: dos episodios empiezan en fechas distintas.
 */
public final class EpisodiosDelPaciente {

	/** Medidas que se muestran por caso en el resumen: las de mas tomas. */
	static final int MEDIDAS_POR_CASO = 6;

	private EpisodiosDelPaciente() {
	}

	/** Un caso, sin sus sesiones. */
	public record Caso(
			long casoId,
			int numeroCaso,
			String estado,
			String diagnostico,
			Instant abiertoEn,
			Instant cerradoEn,
			String motivoCierre) {

		boolean activo() {
			return "ACTIVO".equals(estado);
		}
	}

	/**
	 * Una sesion cerrada de un caso.
	 *
	 * @param lateralidad el lado del dolor
	 */
	public record SesionDeCaso(
			long casoId,
			long sesionId,
			Instant cerradaEn,
			boolean presente,
			Integer dolor,
			String zona,
			String lateralidad,
			Long profesional,
			List<Toma> tomas) {

		public SesionDeCaso {
			tomas = tomas == null ? List.of() : List.copyOf(tomas);
		}
	}

	/** El valor de una medida en una sesion. */
	public record Toma(String codigo, String nombre, String unidad, String lateralidad, BigDecimal valor) {
	}

	/** Lo que el resumen dice de un caso. */
	public record ResumenDeCaso(
			Caso caso,
			String problema,
			String lateralidad,
			int sesiones,
			Integer dolorInicial,
			Integer dolorFinal,
			Long profesionalPrincipal,
			List<MedidaResumida> medidas,
			Long comparableCon) {

		public ResumenDeCaso {
			medidas = medidas == null ? List.of() : List.copyOf(medidas);
		}
	}

	/** Una medida de un caso: su primer y su ultimo valor. */
	public record MedidaResumida(
			String nombre, String unidad, String lateralidad, BigDecimal inicial, BigDecimal valorFinal) {
	}

	/** Un valor de una serie alineada por numero de sesion presente. */
	public record PuntoNumerado(int numero, BigDecimal valor) {
	}

	/** Un episodio con su problema y su serie de dolor. */
	public record Episodio(Caso caso, String problema, List<PuntoNumerado> dolor) {

		public Episodio {
			dolor = dolor == null ? List.of() : List.copyOf(dolor);
		}
	}

	/** Una medida que esta en los dos episodios. */
	public record MedidaComparada(
			String nombre,
			String unidad,
			String lateralidad,
			List<PuntoNumerado> actual,
			List<PuntoNumerado> anterior) {

		public MedidaComparada {
			actual = actual == null ? List.of() : List.copyOf(actual);
			anterior = anterior == null ? List.of() : List.copyOf(anterior);
		}
	}

	/** Los dos episodios alineados. */
	public record Comparacion(Episodio actual, Episodio anterior, List<MedidaComparada> medidas) {

		public Comparacion {
			medidas = medidas == null ? List.of() : List.copyOf(medidas);
		}
	}

	// =================================================================================
	// Resumen
	// =================================================================================

	/**
	 * Un resumen por caso: activos primero, luego por apertura descendente.
	 *
	 * @param sesiones las sesiones de todos los casos, en cualquier orden
	 */
	public static List<ResumenDeCaso> resumir(List<Caso> casos, List<SesionDeCaso> sesiones) {
		Map<Long, List<SesionDeCaso>> porCaso = porCaso(sesiones);
		Map<Long, String> problemas = new HashMap<>();
		List<ResumenDeCaso> sinComparar = new ArrayList<>();
		for (Caso caso : casos) {
			List<SesionDeCaso> delCaso = porCaso.getOrDefault(caso.casoId(), List.of());
			List<SesionDeCaso> presentes = delCaso.stream().filter(SesionDeCaso::presente).toList();
			String problema = problema(delCaso);
			problemas.put(caso.casoId(), problema);
			List<Integer> dolor = presentes.stream().map(SesionDeCaso::dolor).filter(Objects::nonNull).toList();
			sinComparar.add(new ResumenDeCaso(
					caso,
					problema,
					ladoDelProblema(delCaso),
					presentes.size(),
					dolor.isEmpty() ? null : dolor.getFirst(),
					dolor.isEmpty() ? null : dolor.getLast(),
					masFrecuente(presentes.stream().map(SesionDeCaso::profesional).toList()),
					medidas(presentes),
					null));
		}
		List<ResumenDeCaso> resumenes = sinComparar.stream()
				.map(r -> new ResumenDeCaso(r.caso(), r.problema(), r.lateralidad(), r.sesiones(), r.dolorInicial(),
						r.dolorFinal(), r.profesionalPrincipal(), r.medidas(),
						comparableCon(r.caso(), r.problema(), casos, problemas)))
				.sorted(Comparator.comparing((ResumenDeCaso r) -> r.caso().activo() ? 0 : 1)
						.thenComparing(r -> r.caso().abiertoEn(), Comparator.reverseOrder())
						.thenComparing(r -> r.caso().casoId(), Comparator.reverseOrder()))
				.toList();
		return resumenes;
	}

	/** El caso CERRADO mas reciente abierto antes que este, con el mismo problema. */
	static Long comparableCon(Caso caso, String problema, List<Caso> casos, Map<Long, String> problemas) {
		if (problema == null) {
			return null;
		}
		String buscado = problema.toLowerCase(Locale.ROOT);
		return casos.stream()
				.filter(c -> c.casoId() != caso.casoId() && !c.activo())
				.filter(c -> c.abiertoEn().isBefore(caso.abiertoEn()))
				.filter(c -> problemas.get(c.casoId()) != null
						&& problemas.get(c.casoId()).toLowerCase(Locale.ROOT).equals(buscado))
				.max(Comparator.comparing(Caso::abiertoEn))
				.map(Caso::casoId)
				.orElse(null);
	}

	private static List<MedidaResumida> medidas(List<SesionDeCaso> presentes) {
		Map<String, List<Toma>> porMedida = new LinkedHashMap<>();
		for (SesionDeCaso sesion : presentes) {
			for (Toma toma : sesion.tomas()) {
				porMedida.computeIfAbsent(clave(toma), k -> new ArrayList<>()).add(toma);
			}
		}
		return porMedida.values().stream()
				.sorted(Comparator.comparingInt((List<Toma> tomas) -> tomas.size()).reversed())
				.limit(MEDIDAS_POR_CASO)
				.map(tomas -> new MedidaResumida(tomas.getLast().nombre(), tomas.getLast().unidad(),
						tomas.getLast().lateralidad(), tomas.getFirst().valor(), tomas.getLast().valor()))
				.toList();
	}

	// =================================================================================
	// Comparacion
	// =================================================================================

	/** Los dos episodios alineados por numero de sesion presente; medidas solo las de los dos. */
	public static Comparacion comparar(
			Caso actual, List<SesionDeCaso> sesionesActual, Caso anterior, List<SesionDeCaso> sesionesAnterior) {
		List<SesionDeCaso> presentesActual = presentesEnOrden(sesionesActual);
		List<SesionDeCaso> presentesAnterior = presentesEnOrden(sesionesAnterior);
		Map<String, List<PuntoNumerado>> seriesActual = series(presentesActual);
		Map<String, List<PuntoNumerado>> seriesAnterior = series(presentesAnterior);
		Map<String, Toma> ultimaTomaActual = ultimasTomas(presentesActual);

		List<MedidaComparada> medidas = new ArrayList<>();
		for (Map.Entry<String, List<PuntoNumerado>> entrada : seriesActual.entrySet()) {
			List<PuntoNumerado> otra = seriesAnterior.get(entrada.getKey());
			if (otra == null) {
				continue;
			}
			Toma toma = ultimaTomaActual.get(entrada.getKey());
			medidas.add(new MedidaComparada(toma.nombre(), toma.unidad(), toma.lateralidad(), entrada.getValue(), otra));
		}
		return new Comparacion(episodio(actual, sesionesActual, presentesActual),
				episodio(anterior, sesionesAnterior, presentesAnterior), medidas);
	}

	private static Episodio episodio(Caso caso, List<SesionDeCaso> sesiones, List<SesionDeCaso> presentes) {
		List<PuntoNumerado> dolor = new ArrayList<>();
		for (int i = 0; i < presentes.size(); i++) {
			if (presentes.get(i).dolor() != null) {
				dolor.add(new PuntoNumerado(i + 1, BigDecimal.valueOf(presentes.get(i).dolor())));
			}
		}
		return new Episodio(caso, problema(sesiones), dolor);
	}

	private static Map<String, List<PuntoNumerado>> series(List<SesionDeCaso> presentes) {
		Map<String, List<PuntoNumerado>> series = new LinkedHashMap<>();
		for (int i = 0; i < presentes.size(); i++) {
			for (Toma toma : presentes.get(i).tomas()) {
				series.computeIfAbsent(clave(toma), k -> new ArrayList<>()).add(new PuntoNumerado(i + 1, toma.valor()));
			}
		}
		return series;
	}

	private static Map<String, Toma> ultimasTomas(List<SesionDeCaso> presentes) {
		Map<String, Toma> ultimas = new HashMap<>();
		presentes.forEach(s -> s.tomas().forEach(t -> ultimas.put(clave(t), t)));
		return ultimas;
	}

	// =================================================================================
	// Auxiliares
	// =================================================================================

	private static Map<Long, List<SesionDeCaso>> porCaso(List<SesionDeCaso> sesiones) {
		Map<Long, List<SesionDeCaso>> porCaso = new HashMap<>();
		for (SesionDeCaso sesion : enOrden(sesiones)) {
			porCaso.computeIfAbsent(sesion.casoId(), k -> new ArrayList<>()).add(sesion);
		}
		return porCaso;
	}

	private static List<SesionDeCaso> enOrden(List<SesionDeCaso> sesiones) {
		return sesiones.stream()
				.sorted(Comparator.comparing(SesionDeCaso::cerradaEn).thenComparing(SesionDeCaso::sesionId))
				.toList();
	}

	private static List<SesionDeCaso> presentesEnOrden(List<SesionDeCaso> sesiones) {
		return enOrden(sesiones).stream().filter(SesionDeCaso::presente).toList();
	}

	private static String problema(List<SesionDeCaso> sesiones) {
		return ReglasDeLectura.problema(enOrden(sesiones).stream()
				.map(s -> new ReglasDeLectura.ZonaYLado(s.zona(), s.lateralidad()))
				.toList());
	}

	/** El lado de las sesiones que dan el problema: el mas frecuente entre las que tienen zona. */
	private static String ladoDelProblema(List<SesionDeCaso> sesiones) {
		return masFrecuente(sesiones.stream()
				.filter(s -> s.zona() != null && !s.zona().isBlank())
				.map(SesionDeCaso::lateralidad)
				.filter(l -> l != null && !"NO_APLICA".equals(l))
				.toList());
	}

	/** El mas frecuente; empate: el que aparece primero. */
	private static <T> T masFrecuente(List<T> valores) {
		Map<T, Integer> veces = new LinkedHashMap<>();
		valores.stream().filter(Objects::nonNull).forEach(v -> veces.merge(v, 1, Integer::sum));
		T elegido = null;
		int maximo = 0;
		for (Map.Entry<T, Integer> entrada : veces.entrySet()) {
			if (entrada.getValue() > maximo) {
				elegido = entrada.getKey();
				maximo = entrada.getValue();
			}
		}
		return elegido;
	}

	private static String clave(Toma toma) {
		return toma.codigo() + "|" + toma.lateralidad();
	}
}
