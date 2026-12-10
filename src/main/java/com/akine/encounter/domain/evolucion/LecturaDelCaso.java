package com.akine.encounter.domain.evolucion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Lo que la pestana Evolucion del paciente lee de un caso, ademas de los indicadores de M31. Los
 * textos ya vienen armados: describen, no aconsejan.
 *
 * @param problema            zona y lado mas frecuentes del dolor, p. ej. "Rodilla derecha"
 * @param desdeLaUltimaSesion {@code null} si el caso no tiene sesiones
 */
public record LecturaDelCaso(
		String problema,
		List<SesionLeida> sesiones,
		CambioDelDolor cambioDelDolor,
		List<Hueco> huecos,
		List<EventoDelPlan> eventosDelPlan,
		List<LecturaDeMedida> medidas,
		List<ItemParaHoy> paraHoy,
		DesdeLaUltimaSesion desdeLaUltimaSesion) {

	public LecturaDelCaso {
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
	 */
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
			String texto) {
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
	 * Un item de la linea "Para hoy".
	 *
	 * @param clave el nombre de una {@link ClaveParaHoy}
	 */
	public record ItemParaHoy(String clave, String texto, boolean requiereAccion) {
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
