package com.akine.encounter.api.dto;

import com.akine.clinical.spi.PlanVigenteSnapshot;
import com.akine.encounter.application.EvolucionDelCasoView;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * La evolucion de un Caso Clinico (M31). Se calcula al leer y no se guarda.
 *
 * <p>Los tipos anidados llevan el prefijo {@code EvolucionDelCaso}: springdoc los publica por su
 * nombre simple, y {@code SchemaNameCollisionTest} falla si dos se llaman igual.
 */
@Schema(description = "Evolucion de un caso clinico: indicadores y alertas calculados sobre sus "
		+ "sesiones cerradas. Sugerencia para revisar, no indicacion")
public record EvolucionDelCasoResponse(

		@Schema(description = "Caso analizado", example = "41")
		long casoId,

		@Schema(description = "Numero del caso dentro de la historia", example = "2")
		int numeroCaso,

		@Schema(description = "ACTIVO o CERRADO", example = "ACTIVO")
		String estadoCaso,

		@Schema(description = "Diagnostico presuntivo del caso")
		String diagnosticoPresuntivo,

		@Schema(description = "Objetivo terapeutico del caso")
		String objetivoTerapeutico,

		@Schema(description = "Sesiones cerradas que entraron en el analisis", example = "9")
		int sesionesAnalizadas,

		@Schema(description = "De esas, las de asistencia PRESENTE", example = "8")
		int sesionesPresentes,

		@Schema(description = "Fecha de la primera sesion analizada, en la zona de la sede")
		LocalDate desde,

		@Schema(description = "Fecha de la ultima sesion analizada, en la zona de la sede")
		LocalDate hasta,

		@Schema(description = "Alertas, primero las de ATENCION. Con menos de tres sesiones "
				+ "presentes trae solo DATOS_INSUFICIENTES")
		List<EvolucionDelCasoHallazgoResponse> hallazgos,

		@Schema(description = "Indicadores calculados")
		EvolucionDelCasoIndicadoresResponse indicadores,

		@Schema(description = "Plan ACTIVO o SUSPENDIDO del caso. Ausente si no tiene")
		EvolucionDelCasoPlanResponse plan,

		@Schema(description = "Lo que el analisis dejo afuera: sesiones sin caso, recorte por tope")
		List<String> advertencias,

		@Schema(description = "Las alertas estan prendidas (M31 y la funcion de IA del centro). Si no, "
				+ "hallazgos viene vacio")
		boolean alertasDisponibles,

		@Schema(description = "La zona y el lado del caso como se leen, p. ej. \"Rodilla derecha\" o "
				+ "\"Columna lumbar\". Si el caso no tiene zona, la zona y el lado mas frecuentes del dolor en "
				+ "las sesiones. Ausente si no hay ninguno", example = "Rodilla derecha")
		String problema,

		@Schema(description = "Las sesiones cerradas analizadas, de la mas vieja a la mas nueva")
		List<EvolucionDelCasoSesion> sesiones,

		@Schema(description = "Cambio del dolor: promedio de las 2 primeras sesiones con EVA contra el "
				+ "de las 3 ultimas")
		EvolucionDelCasoCambioDelDolor cambioDelDolor,

		@Schema(description = "Tramos de 14 dias o mas entre sesiones presentes consecutivas")
		List<EvolucionDelCasoHueco> huecos,

		@Schema(description = "Una marca por version del plan del caso")
		List<EvolucionDelCasoEventoDelPlan> eventosDelPlan,

		@Schema(description = "La linea \"Para hoy\". Sin items en un caso cerrado")
		EvolucionDelCasoParaHoy paraHoy,

		@Schema(description = "Lo que paso desde la ultima sesion. Ausente si el caso no tiene sesiones")
		EvolucionDelCasoDesdeLaUltimaSesion desdeLaUltimaSesion,

		@Schema(description = "Zona del caso. Ausente si el caso no tiene zona cargada", example = "RODILLA",
				allowableValues = {"CABEZA_ATM", "CERVICAL", "DORSAL", "LUMBAR", "SACRO_COXIS", "TORAX",
						"ABDOMEN_PELVIS", "HOMBRO", "BRAZO", "CODO", "ANTEBRAZO", "MUNECA_MANO", "CADERA",
						"MUSLO", "RODILLA", "PIERNA", "TOBILLO_PIE", "HEMICUERPO", "GENERAL", "OTRA"})
		String zona,

		@Schema(description = "Lado del caso; si no tiene zona, el del dolor en sus sesiones. Ausente si no "
				+ "aplica", example = "DERECHA", allowableValues = {"IZQUIERDA", "DERECHA", "BILATERAL"})
		String lateralidad) {

	public static EvolucionDelCasoResponse de(EvolucionDelCasoView vista) {
		AnalisisDeEvolucion analisis = vista.analisis();
		AnalisisDeEvolucion.Indicadores ind = analisis.indicadores();
		LecturaDelCaso lectura = vista.lectura();
		return new EvolucionDelCasoResponse(
				vista.casoId(),
				vista.numeroCaso(),
				vista.estadoCaso(),
				vista.diagnosticoPresuntivo(),
				vista.objetivoTerapeutico(),
				analisis.sesionesAnalizadas(),
				analisis.sesionesPresentes(),
				analisis.desde(),
				analisis.hasta(),
				vista.hallazgos().stream()
						.map(h -> new EvolucionDelCasoHallazgoResponse(h.codigo().name(),
								h.severidad().name(), h.texto(), h.sesiones(), h.turnos()))
						.toList(),
				new EvolucionDelCasoIndicadoresResponse(
						EvolucionDelCasoSerieResponse.de(ind.dolor()),
						EvolucionDelCasoConteoResponse.de(ind.evolucion()),
						EvolucionDelCasoConteoResponse.de(ind.tolerancia()),
						mediciones(ind, lectura),
						EvolucionDelCasoAdherenciaResponse.de(ind.adherencia()),
						new EvolucionDelCasoFrecuenciaResponse(ind.frecuencia().semanas(),
								ind.frecuencia().realPorSemana(), ind.frecuencia().planificadaPorSemana()),
						ind.tratamientos().stream()
								.map(t -> new EvolucionDelCasoTratamientoResponse(t.practicaId(),
										t.practica(), t.sesiones(), t.ultima(), t.primera()))
								.toList()),
				EvolucionDelCasoPlanResponse.de(vista.plan()),
				vista.advertencias(),
				vista.alertasDisponibles(),
				lectura == null ? null : lectura.problema(),
				lectura == null ? List.of() : lectura.sesiones().stream().map(EvolucionDelCasoSesion::de).toList(),
				lectura == null ? null : EvolucionDelCasoCambioDelDolor.de(lectura.cambioDelDolor()),
				lectura == null ? List.of() : lectura.huecos().stream()
						.map(h -> new EvolucionDelCasoHueco(h.desde(), h.hasta(), h.dias(), h.texto())).toList(),
				lectura == null ? List.of() : lectura.eventosDelPlan().stream()
						.map(e -> new EvolucionDelCasoEventoDelPlan(e.version(), e.fecha(), e.frecuenciaSemanal(),
								e.duracionSemanas(), e.texto()))
						.toList(),
				lectura == null ? null : new EvolucionDelCasoParaHoy(lectura.paraHoy().stream()
						.map(i -> new EvolucionDelCasoItemParaHoy(i.clave(), i.texto(), i.requiereAccion())).toList()),
				lectura == null ? null : EvolucionDelCasoDesdeLaUltimaSesion.de(lectura.desdeLaUltimaSesion()),
				lectura == null ? null : lectura.zona(),
				lectura == null ? null : lectura.lateralidad());
	}

	/** Las medidas del catalogo y despues las actividades del caso, como medidas de funcion. */
	private static List<EvolucionDelCasoMedicionResponse> mediciones(
			AnalisisDeEvolucion.Indicadores ind, LecturaDelCaso lectura) {
		List<EvolucionDelCasoMedicionResponse> mediciones = new java.util.ArrayList<>(
				ind.mediciones().stream().map(s -> EvolucionDelCasoMedicionResponse.de(s, lectura)).toList());
		if (lectura != null) {
			lectura.actividades().stream().map(EvolucionDelCasoMedicionResponse::de).forEach(mediciones::add);
		}
		return mediciones;
	}

	@Schema(description = "Una alerta de evolucion con lo que la origina (RF-M31-002)")
	public record EvolucionDelCasoHallazgoResponse(
			@Schema(description = "Codigo de la alerta", example = "DOLOR_SIN_MEJORA",
					allowableValues = {"DATOS_INSUFICIENTES", "DOLOR_SIN_MEJORA", "DOLOR_EN_AUMENTO",
							"EVOLUCION_DESFAVORABLE", "MALA_TOLERANCIA", "MEDICION_SIN_CAMBIO",
							"MEDICION_EMPEORA", "BAJA_ADHERENCIA", "FRECUENCIA_BAJO_PLAN",
							"PLAN_COMPLETO_ABIERTO", "PLAN_EXCEDIDO_EN_TIEMPO", "SIN_PLAN_ACTIVO",
							"CONDUCTA_SIN_SEGUIR", "SIN_MEDICIONES"})
			String codigo,
			@Schema(description = "INFO o ATENCION", example = "ATENCION",
					allowableValues = {"INFO", "ATENCION"})
			String severidad,
			@Schema(description = "Que se observo. No indica conducta")
			String texto,
			@Schema(description = "Sesiones que la disparan")
			List<Long> sesiones,
			@Schema(description = "Turnos que la disparan (inasistencias)")
			List<Long> turnos) {
	}

	@Schema(description = "Indicadores de evolucion del caso")
	public record EvolucionDelCasoIndicadoresResponse(
			@Schema(description = "Dolor EVA por sesion presente")
			EvolucionDelCasoSerieResponse dolor,
			@Schema(description = "Evolucion declarada: MEJOR, IGUAL, PEOR, SIN_REFERENCIA")
			EvolucionDelCasoConteoResponse evolucion,
			@Schema(description = "Tolerancia: BUENA, REGULAR, MALA")
			EvolucionDelCasoConteoResponse tolerancia,
			@Schema(description = "Una serie por medida numerica y lado, y despues una por actividad del caso "
					+ "con algun valor (actividad = true)")
			List<EvolucionDelCasoMedicionResponse> mediciones,
			EvolucionDelCasoAdherenciaResponse adherencia,
			EvolucionDelCasoFrecuenciaResponse frecuencia,
			@Schema(description = "Practicas realizadas en el caso")
			List<EvolucionDelCasoTratamientoResponse> tratamientos) {
	}

	@Schema(description = "Un valor de una serie, con la sesion de donde sale")
	public record EvolucionDelCasoPuntoResponse(long sesionId, LocalDate fecha, BigDecimal valor,
			@Schema(description = "Zona del dolor, solo en la serie de dolor") String zona) {
	}

	@Schema(description = "Serie de valores con su primer valor, el ultimo y la diferencia")
	public record EvolucionDelCasoSerieResponse(
			List<EvolucionDelCasoPuntoResponse> puntos,
			BigDecimal primero,
			BigDecimal ultimo,
			@Schema(description = "Ultimo menos primero. Ausente si no corresponde restar")
			BigDecimal diferencia) {

		static EvolucionDelCasoSerieResponse de(AnalisisDeEvolucion.Serie serie) {
			return new EvolucionDelCasoSerieResponse(
					serie.puntos().stream()
							.map(p -> new EvolucionDelCasoPuntoResponse(p.sesionId(), p.fecha(), p.valor(), p.zona()))
							.toList(),
					serie.primero(), serie.ultimo(), serie.diferencia());
		}
	}

	@Schema(description = "Serie de una medida por definicion y lado, o de una actividad del caso "
			+ "(actividad = true): FUNCION, de 0 a 10 en \"/10\", mejora cuando sube")
	public record EvolucionDelCasoMedicionResponse(
			@Schema(description = "La definicion de la medida; en una actividad, el id de la actividad del caso")
			long definicionId,
			@Schema(description = "Codigo de la definicion; en una actividad, \"ACTIVIDAD_\" y su id",
					example = "GONIO_FLEXION_RODILLA")
			String codigo,
			String nombre,
			@Schema(description = "Ausente si la unidad cambio dentro de la serie")
			String unidad,
			@Schema(description = "IZQUIERDA, DERECHA o NO_APLICA")
			String lateralidad,
			@Schema(description = "SUBE o BAJA. Ausente si la definicion no lo declara")
			String mejoraCuando,
			@Schema(description = "La unidad cambio entre sesiones: no se resta ni se evalua")
			boolean unidadesDifieren,
			EvolucionDelCasoSerieResponse serie,
			@Schema(description = "Minimo del rango de la definicion. Ausente si no lo declara")
			BigDecimal minimo,
			@Schema(description = "Maximo del rango de la definicion. Ausente si no lo declara")
			BigDecimal maximo,
			@Schema(description = "Grupo de la medida. FUNCION en las actividades", example = "MOVILIDAD",
					allowableValues = {"FUNCION", "MOVILIDAD", "FUERZA", "EDEMA", "EQUILIBRIO", "OTRO"})
			String grupo,
			@Schema(description = "Cambio que la definicion considera importante: una mejora que llega a "
					+ "el se lee MEJORA_IMPORTANTE. Ausente si la definicion no lo declara")
			BigDecimal cambioImportante,
			@Schema(description = "Meta viva del caso para la medida y el lado. Ausente si no hay")
			EvolucionDelCasoMeta meta,
			@Schema(description = "Fecha de la primera toma")
			LocalDate primeraFecha,
			@Schema(description = "Fecha de la ultima toma")
			LocalDate ultimaFecha,
			@Schema(description = "Sesiones presentes del caso despues de la ultima toma", example = "0")
			int sesionesDesdeUltima,
			@Schema(description = "Lectura de la serie: ultimo contra primero segun el sentido de mejora")
			EvolucionDelCasoLecturaDeMedida lectura,
			@Schema(description = "Es una actividad del caso (las que el paciente quiere recuperar), no una "
					+ "medida del catalogo")
			boolean actividad) {

		static EvolucionDelCasoMedicionResponse de(AnalisisDeEvolucion.SerieDeMedicion s, LecturaDelCaso lectura) {
			LecturaDelCaso.LecturaDeMedida medida = lectura == null ? null : lectura.medidas().stream()
					.filter(m -> m.definicionId() == s.definicionId()
							&& java.util.Objects.equals(m.lateralidad(), s.lateralidad()))
					.findFirst().orElse(null);
			return new EvolucionDelCasoMedicionResponse(s.definicionId(), s.codigo(), s.nombre(),
					s.unidad(), s.lateralidad(), s.mejoraCuando(), s.unidadesDifieren(),
					EvolucionDelCasoSerieResponse.de(s.serie()),
					medida == null ? null : medida.minimo(),
					medida == null ? null : medida.maximo(),
					medida == null ? null : medida.grupo(),
					medida == null ? null : medida.cambioImportante(),
					medida == null || medida.meta() == null ? null
							: new EvolucionDelCasoMeta(medida.meta().valor(), medida.meta().fechaObjetivo()),
					medida == null ? null : medida.primeraFecha(),
					medida == null ? null : medida.ultimaFecha(),
					medida == null ? 0 : medida.sesionesDesdeUltima(),
					medida == null ? null
							: new EvolucionDelCasoLecturaDeMedida(medida.estado().name(), medida.texto()),
					false);
		}

		static EvolucionDelCasoMedicionResponse de(LecturaDelCaso.ActividadLeida a) {
			LecturaDelCaso.LecturaDeMedida medida = a.lectura();
			return new EvolucionDelCasoMedicionResponse(a.actividadId(), "ACTIVIDAD_" + a.actividadId(), a.nombre(),
					"/10", "NO_APLICA", "SUBE", false, EvolucionDelCasoSerieResponse.de(a.serie()),
					medida.minimo(), medida.maximo(), medida.grupo(), null, null,
					medida.primeraFecha(), medida.ultimaFecha(), medida.sesionesDesdeUltima(),
					new EvolucionDelCasoLecturaDeMedida(medida.estado().name(), medida.texto()),
					true);
		}
	}

	@Schema(description = "Meta del caso para una medida")
	public record EvolucionDelCasoMeta(
			@Schema(description = "Valor a alcanzar") BigDecimal valor,
			@Schema(description = "Fecha objetivo. Ausente si no se fijo") LocalDate fechaObjetivo) {
	}

	@Schema(description = "Lectura de una serie de medicion. Describe, no indica conducta")
	public record EvolucionDelCasoLecturaDeMedida(
			@Schema(description = "Como cambio la serie", example = "MEJORA",
					allowableValues = {"POCOS_DATOS", "MEJORA_IMPORTANTE", "MEJORA", "SIN_CAMBIO", "EMPEORA"})
			String estado,
			@Schema(description = "La lectura en palabras", example = "Mejora (95 → 118 grados)")
			String texto) {
	}

	@Schema(description = "Cuantas veces aparece cada valor y los ultimos cinco en orden")
	public record EvolucionDelCasoConteoResponse(Map<String, Integer> porValor, List<String> ultimos) {

		static EvolucionDelCasoConteoResponse de(AnalisisDeEvolucion.Conteo conteo) {
			return new EvolucionDelCasoConteoResponse(conteo.porValor(), conteo.ultimos());
		}
	}

	@Schema(description = "Adherencia sobre las citas del caso. Las cancelaciones del profesional "
			+ "o de la institucion no cuentan")
	public record EvolucionDelCasoAdherenciaResponse(
			int citas,
			int inasistencias,
			@Schema(description = "Turnos AUSENTE") int ausentesEnTurno,
			@Schema(description = "Turnos cancelados por el paciente") int canceladosPorPaciente,
			@Schema(description = "Sesiones AUSENTE cuyo turno no estaba ya contado") int ausentesEnSesion,
			@Schema(description = "Inasistencias sobre citas. Ausente sin citas") Integer porcentaje) {

		static EvolucionDelCasoAdherenciaResponse de(AnalisisDeEvolucion.Adherencia a) {
			return new EvolucionDelCasoAdherenciaResponse(a.citas(), a.inasistencias(),
					a.ausentesEnTurno(), a.canceladosPorPaciente(), a.ausentesEnSesion(), a.porcentaje());
		}
	}

	@Schema(description = "Sesiones presentes por semana en la ventana, contra el plan")
	public record EvolucionDelCasoFrecuenciaResponse(
			int semanas,
			BigDecimal realPorSemana,
			@Schema(description = "Ausente si no hay plan o no declara frecuencia")
			Integer planificadaPorSemana) {
	}

	@Schema(description = "Una practica realizada en el caso. La lista viene ordenada por la primera "
			+ "sesion en que aparece")
	public record EvolucionDelCasoTratamientoResponse(
			Long practicaId, String practica, int sesiones, LocalDate ultima,
			@Schema(description = "Fecha de la primera sesion en que aparece") LocalDate primera) {
	}

	@Schema(description = "Una sesion cerrada del caso")
	public record EvolucionDelCasoSesion(
			long sesionId,
			@Schema(description = "Numero de la sesion dentro del caso", example = "7") Integer numero,
			@Schema(description = "Fecha de cierre, en la zona de la sede") LocalDate fecha,
			@Schema(description = "Asistencia PRESENTE") boolean presente,
			@Schema(description = "Dolor EVA de 0 a 10", example = "4") Integer dolor,
			@Schema(description = "Zona del dolor con su lado", example = "Rodilla derecha") String zona,
			@Schema(description = "Lo que refiere el paciente", example = "MEJOR",
					allowableValues = {"MEJOR", "IGUAL", "PEOR", "SIN_REFERENCIA"}) String refiere,
			@Schema(description = "Tolerancia al tratamiento", example = "BUENA",
					allowableValues = {"BUENA", "REGULAR", "MALA"}) String tolerancia,
			@Schema(description = "Ids de las practicas aplicadas, sin repetir") List<Long> practicas,
			@Schema(description = "Membership del profesional que la atendio") Long profesionalId,
			@Schema(description = "Nombre del profesional") String profesionalNombre,
			@Schema(description = "La atendio alguien que no es el profesional habitual del caso")
			boolean reemplazo) {

		static EvolucionDelCasoSesion de(LecturaDelCaso.SesionLeida s) {
			return new EvolucionDelCasoSesion(s.sesionId(), s.numero(), s.fecha(), s.presente(), s.dolor(), s.zona(),
					s.refiere(), s.tolerancia(), s.practicas(), s.profesionalId(), s.profesionalNombre(),
					s.reemplazo());
		}
	}

	@Schema(description = "Cambio del dolor del caso. Describe, no indica conducta")
	public record EvolucionDelCasoCambioDelDolor(
			@Schema(description = "Lectura del cambio", example = "MEJORA_IMPORTANTE",
					allowableValues = {"POCOS_DATOS", "EMPEZO_BAJO", "MEJORA_IMPORTANTE", "MEJORA", "SIN_CAMBIO",
							"EMPEORA"})
			String estado,
			@Schema(description = "Sesiones presentes con EVA", example = "13") int sesiones,
			@Schema(description = "Promedio de las 2 primeras sesiones con EVA", example = "7")
			BigDecimal promedioInicial,
			@Schema(description = "Promedio de las 3 ultimas, sin solaparse con las 2 primeras", example = "3")
			BigDecimal promedioFinal,
			@Schema(description = "EVA de la primera sesion") Integer primero,
			@Schema(description = "EVA de la ultima sesion") Integer ultimo,
			@Schema(description = "Promedio inicial menos 2: la linea de referencia", example = "5")
			BigDecimal referencia,
			@Schema(description = "La lectura en palabras", example = "Mejora importante (de 7 a 3)")
			String texto) {

		static EvolucionDelCasoCambioDelDolor de(LecturaDelCaso.CambioDelDolor c) {
			return new EvolucionDelCasoCambioDelDolor(c.estado().name(), c.sesiones(), c.promedioInicial(),
					c.promedioFinal(), c.primero(), c.ultimo(), c.referencia(), c.texto());
		}
	}

	@Schema(description = "Un tramo sin sesiones entre dos sesiones presentes")
	public record EvolucionDelCasoHueco(
			LocalDate desde,
			LocalDate hasta,
			@Schema(description = "Dias entre las dos sesiones", example = "20") int dias,
			@Schema(example = "Sin sesiones: 3 semanas") String texto) {
	}

	@Schema(description = "Una version del plan del caso")
	public record EvolucionDelCasoEventoDelPlan(
			@Schema(example = "2") int version,
			@Schema(description = "Cuando se registro la version") LocalDate fecha,
			Integer frecuenciaSemanal,
			Integer duracionSemanas,
			@Schema(example = "Plan v1: 2 por semana, 8 semanas") String texto) {
	}

	@Schema(description = "La linea \"Para hoy\": dolor, sesion del plan, autorizaciones, reevaluacion "
			+ "y turno de hoy, en ese orden y solo los que aplican")
	public record EvolucionDelCasoParaHoy(List<EvolucionDelCasoItemParaHoy> items) {
	}

	@Schema(description = "Un item de \"Para hoy\"")
	public record EvolucionDelCasoItemParaHoy(
			@Schema(example = "SESION_DEL_PLAN",
					allowableValues = {"DOLOR", "SESION_DEL_PLAN", "AUTORIZACIONES", "REEVALUAR", "TURNO_HOY"})
			String clave,
			@Schema(example = "Sesión 13 de 16 del plan") String texto,
			@Schema(description = "Pide hacer algo: se resalta") boolean requiereAccion) {
	}

	@Schema(description = "Lo que paso desde la ultima sesion del caso")
	public record EvolucionDelCasoDesdeLaUltimaSesion(
			long sesionId,
			LocalDate fecha,
			@Schema(description = "Quien la atendio") String profesionalNombre,
			@Schema(description = "No la atendio el profesional habitual") boolean fueReemplazo,
			@Schema(description = "El profesional habitual, solo si fue reemplazo") String profesionalHabitual,
			@Schema(description = "Proxima conducta, indicaciones y nota de cierre de esa sesion")
			List<String> quedoDicho,
			@Schema(description = "Adjuntos nuevos e inasistencias desde esa sesion") List<String> cambios,
			@Schema(description = "Medidas que no se tomaron en la ultima sesion")
			List<EvolucionDelCasoMedidaAtrasada> medidasAtrasadas,
			@Schema(description = "Medidas tomadas en la ultima sesion") int medidasAlDia) {

		static EvolucionDelCasoDesdeLaUltimaSesion de(LecturaDelCaso.DesdeLaUltimaSesion d) {
			if (d == null) {
				return null;
			}
			return new EvolucionDelCasoDesdeLaUltimaSesion(d.sesionId(), d.fecha(), d.profesionalNombre(),
					d.fueReemplazo(), d.profesionalHabitual(), d.quedoDicho(), d.cambios(),
					d.medidasAtrasadas().stream()
							.map(m -> new EvolucionDelCasoMedidaAtrasada(m.nombre(), m.ultimaFecha(), m.sesionesDesde()))
							.toList(),
					d.medidasAlDia());
		}
	}

	@Schema(description = "Una medida que no se tomo en la ultima sesion")
	public record EvolucionDelCasoMedidaAtrasada(
			@Schema(example = "Flexion de rodilla derecha") String nombre,
			LocalDate ultimaFecha,
			@Schema(description = "Sesiones presentes desde la ultima toma", example = "2") int sesionesDesde) {
	}

	@Schema(description = "Plan vigente del caso con su avance")
	public record EvolucionDelCasoPlanResponse(
			long planId,
			@Schema(description = "ACTIVO o SUSPENDIDO") String estado,
			int versionVigente,
			String objetivos,
			Integer frecuenciaSemanal,
			Integer duracionSemanas,
			boolean completo,
			List<EvolucionDelCasoItemDePlanResponse> items) {

		static EvolucionDelCasoPlanResponse de(PlanVigenteSnapshot plan) {
			if (plan == null) {
				return null;
			}
			return new EvolucionDelCasoPlanResponse(plan.planId(), plan.estado(), plan.versionVigente(),
					plan.objetivos(), plan.frecuenciaSemanal(), plan.duracionSemanas(), plan.completo(),
					plan.items().stream()
							.map(i -> new EvolucionDelCasoItemDePlanResponse(i.ofertaId(), i.ofertaNombre(),
									i.planificadas(), i.realizadas(), i.canceladas(), i.completo()))
							.toList());
		}
	}

	@Schema(description = "Avance de una oferta del plan")
	public record EvolucionDelCasoItemDePlanResponse(
			long ofertaId, String ofertaNombre, int planificadas, int realizadas, int canceladas,
			boolean completo) {
	}
}
