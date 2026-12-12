package com.akine.encounter.domain.evolucion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Lo que la pestana Evolucion del paciente lee de un caso, ademas de los indicadores de M31. Los
 * textos ya vienen armados: describen, no aconsejan.
 *
 * @param problema            la zona y el lado del caso, p. ej. "Rodilla derecha"; si el caso no
 *                            tiene zona, la zona y el lado mas frecuentes del dolor en sus sesiones
 * @param desdeLaUltimaSesion {@code null} si el caso no tiene sesiones
 * @param zona                la zona del caso ({@code ZonaCorporal}); {@code null} si no tiene
 * @param lateralidad         el lado del caso, o si no tiene zona el del dolor en sus sesiones;
 *                            {@code null} si no aplica
 * @param actividades         las actividades del caso que tienen al menos un valor
 */
@SuppressWarnings("java:S107")
public record LecturaDelCaso(
		String problema,
		List<SesionLeida> sesiones,
		CambioDelDolor cambioDelDolor,
		List<Hueco> huecos,
		List<EventoDelPlan> eventosDelPlan,
		List<LecturaDeMedida> medidas,
		List<ItemParaHoy> paraHoy,
		DesdeLaUltimaSesion desdeLaUltimaSesion,
		String zona,
		String lateralidad,
		List<ActividadLeida> actividades) {

	/** Sin zona del caso ni actividades. */
	@SuppressWarnings("java:S107")
	public LecturaDelCaso(
			String problema,
			List<SesionLeida> sesiones,
			CambioDelDolor cambioDelDolor,
			List<Hueco> huecos,
			List<EventoDelPlan> eventosDelPlan,
			List<LecturaDeMedida> medidas,
			List<ItemParaHoy> paraHoy,
			DesdeLaUltimaSesion desdeLaUltimaSesion) {
		this(problema, sesiones, cambioDelDolor, huecos, eventosDelPlan, medidas, paraHoy, desdeLaUltimaSesion,
				null, null, null);
	}

	public LecturaDelCaso {
		actividades = actividades == null ? List.of() : List.copyOf(actividades);
		sesiones = sesiones == null ? List.of() : List.copyOf(sesiones);
		huecos = huecos == null ? List.of() : List.copyOf(huecos);
		eventosDelPlan = eventosDelPlan == null ? List.of() : List.copyOf(eventosDelPlan);
		medidas = medidas == null ? List.of() : List.copyOf(medidas);
		paraHoy = paraHoy == null ? List.of() : List.copyOf(paraHoy);
	}

	/** Estados del cambio del dolor (D5) y de la lectura de una medida. */
	public enum Estado {
		POCOS_DATOS,
		EMPEZO_BAJO,
		MEJORA_IMPORTANTE,
		MEJORA,
		SIN_CAMBIO,
		EMPEORA
	}

	/**
	 * Una sesion cerrada del caso.
	 *
	 * @param refiere     lo que refiere el paciente: {@code MEJOR}, {@code IGUAL}, {@code PEOR} o
	 *                    {@code SIN_REFERENCIA}
	 * @param practicas   ids de las practicas aplicadas, sin repetir
	 * @param reemplazo   la atendio alguien que no es el profesional habitual del caso
	 */
	public record SesionLeida(
			long sesionId,
			Integer numero,
			LocalDate fecha,
			boolean presente,
			Integer dolor,
			String zona,
			String refiere,
			String tolerancia,
			List<Long> practicas,
			Long profesionalId,
			String profesionalNombre,
			boolean reemplazo) {

		public SesionLeida {
			practicas = practicas == null ? List.of() : List.copyOf(practicas);
		}
	}

	/**
	 * El cambio del dolor (D5): promedio de las dos primeras sesiones con EVA contra el de las tres
	 * ultimas, sin solaparse.
	 *
	 * @param referencia promedio inicial menos el cambio relevante
	 */
	public record CambioDelDolor(
			Estado estado,
			int sesiones,
			BigDecimal promedioInicial,
			BigDecimal promedioFinal,
			Integer primero,
			Integer ultimo,
			BigDecimal referencia,
			String texto) {
	}

	/** Un tramo de 14 dias o mas entre dos sesiones presentes consecutivas. */
	public record Hueco(LocalDate desde, LocalDate hasta, int dias, String texto) {
	}

	/** Una version del plan, como marca en el grafico. */
	public record EventoDelPlan(
			int version, LocalDate fecha, Integer frecuenciaSemanal, Integer duracionSemanas, String texto) {
	}

	/**
	 * Lo que se lee de una serie de medicion, por definicion y lado.
	 *
	 * @param sesionesDesdeUltima sesiones presentes del caso despues de la ultima toma
	 * @param grupo               el grupo de la definicion; {@code null} si no se conoce
	 * @param cambioImportante    el cambio que la definicion considera importante, o {@code null}
	 * @param meta                la meta del caso para la medida y el lado, o {@code null}
	 */
	@SuppressWarnings("java:S107")
	public record LecturaDeMedida(
			long definicionId,
			String lateralidad,
			String nombre,
			BigDecimal minimo,
			BigDecimal maximo,
			LocalDate primeraFecha,
			LocalDate ultimaFecha,
			int sesionesDesdeUltima,
			Estado estado,
			String texto,
			String grupo,
			BigDecimal cambioImportante,
			MetaDeMedida meta) {
	}

	/** La meta del caso para una medida. */
	public record MetaDeMedida(BigDecimal valor, LocalDate fechaObjetivo) {
	}

	/**
	 * Una actividad del caso leida como una medida de funcion de 0 a 10 que mejora cuando sube.
	 *
	 * @param serie   un punto por sesion cerrada con valor, en orden
	 * @param lectura la lectura de la serie, igual que la de una medida
	 */
	public record ActividadLeida(
			long actividadId,
			String nombre,
			int orden,
			AnalisisDeEvolucion.Serie serie,
			LecturaDeMedida lectura) {
	}

	/** Que dice cada item de "Para hoy", en el orden en que se muestran. */
	public enum ClaveParaHoy {
		DOLOR,
		SESION_DEL_PLAN,
		AUTORIZACIONES,
		REEVALUAR,
		TURNO_HOY
	}

	/**
	 * Un item de la linea "Para hoy", con las cifras de las que sale el texto (las usa el asistente,
	 * que no devuelve textos).
	 *
	 * @param clave      el nombre de una {@link ClaveParaHoy}
	 * @param valor      DOLOR: el ultimo; SESION_DEL_PLAN: las sesiones del plan hechas;
	 *                   AUTORIZACIONES: las que quedan; si no, {@code null}
	 * @param total      DOLOR: el primero de la ventana; SESION_DEL_PLAN: las planificadas o
	 *                   {@code null}; si no, {@code null}
	 * @param hora       TURNO_HOY: la hora del turno, o {@code null}
	 * @param conElActor TURNO_HOY: el turno es con quien pregunta
	 */
	public record ItemParaHoy(
			String clave, String texto, boolean requiereAccion, Integer valor, Integer total,
			java.time.LocalTime hora, boolean conElActor) {

		/** Solo el texto, sin cifras. */
		public ItemParaHoy(String clave, String texto, boolean requiereAccion) {
			this(clave, texto, requiereAccion, null, null, null, false);
		}
	}

	/** Lo que paso desde la ultima sesion del caso. */
	public record DesdeLaUltimaSesion(
			long sesionId,
			LocalDate fecha,
			String profesionalNombre,
			boolean fueReemplazo,
			String profesionalHabitual,
			List<String> quedoDicho,
			List<String> cambios,
			List<MedidaAtrasada> medidasAtrasadas,
			int medidasAlDia) {

		public DesdeLaUltimaSesion {
			quedoDicho = quedoDicho == null ? List.of() : List.copyOf(quedoDicho);
			cambios = cambios == null ? List.of() : List.copyOf(cambios);
			medidasAtrasadas = medidasAtrasadas == null ? List.of() : List.copyOf(medidasAtrasadas);
		}
	}

	/** Una medida que no se tomo en la ultima sesion. */
	public record MedidaAtrasada(String nombre, LocalDate ultimaFecha, int sesionesDesde) {
	}
}
