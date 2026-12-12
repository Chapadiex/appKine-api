package com.akine.encounter.domain.evolucion;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Lo que la pestana Evolucion del paciente necesita ademas de {@link DatosDelCaso}, ya leido y en
 * tipos planos. Lo consume {@link ReglasDeLectura}.
 *
 * <p>Va aparte de {@link DatosDelCaso} para no cambiar lo que leen las alertas de M31 ni las
 * sugerencias de la fase 2.
 *
 * @param porSesion             lo que falta de cada sesion cerrada, por id
 * @param profesionales         nombre visible por membership
 * @param versionesDelPlan      versiones del plan del caso, de la primera a la ultima
 * @param sesionesPlanificadas  suma de lo planificado en la version vigente; {@code null} sin plan
 * @param autorizaciones        autorizaciones atadas al caso, con su saldo
 * @param adjuntos              adjuntos de la historia subidos despues de la ultima sesion
 * @param turnos                turnos del caso con hora y profesional, para el turno de hoy
 * @param zonaDelCaso           la zona y el lado cargados en el caso (V93); {@code null} si no
 *                              tiene: el problema sale de las sesiones
 * @param metas                 metas vivas del caso (V95)
 * @param actividades           actividades del caso, vivas y sacadas, con sus valores (V96)
 */
@SuppressWarnings("java:S107")
public record DatosDeLectura(
		Map<Long, SesionAmpliada> porSesion,
		Map<Long, String> profesionales,
		List<VersionDelPlan> versionesDelPlan,
		Integer sesionesPlanificadas,
		List<Autorizacion> autorizaciones,
		List<Adjunto> adjuntos,
		List<TurnoAgendado> turnos,
		ZonaDelCaso zonaDelCaso,
		List<Meta> metas,
		List<Actividad> actividades) {

	public DatosDeLectura {
		metas = metas == null ? List.of() : List.copyOf(metas);
		actividades = actividades == null ? List.of() : List.copyOf(actividades);
		porSesion = porSesion == null ? Map.of() : Map.copyOf(porSesion);
		profesionales = profesionales == null ? Map.of() : Map.copyOf(profesionales);
		versionesDelPlan = versionesDelPlan == null ? List.of() : List.copyOf(versionesDelPlan);
		autorizaciones = autorizaciones == null ? List.of() : List.copyOf(autorizaciones);
		adjuntos = adjuntos == null ? List.of() : List.copyOf(adjuntos);
		turnos = turnos == null ? List.of() : List.copyOf(turnos);
	}

	/** Sin zona del caso, metas ni actividades: lo que la pestana leia antes de V93. */
	@SuppressWarnings("java:S107")
	public DatosDeLectura(
			Map<Long, SesionAmpliada> porSesion,
			Map<Long, String> profesionales,
			List<VersionDelPlan> versionesDelPlan,
			Integer sesionesPlanificadas,
			List<Autorizacion> autorizaciones,
			List<Adjunto> adjuntos,
			List<TurnoAgendado> turnos) {
		this(porSesion, profesionales, versionesDelPlan, sesionesPlanificadas, autorizaciones, adjuntos, turnos,
				null, null, null);
	}

	/** Sin nada mas que lo de {@link DatosDelCaso}. */
	public static DatosDeLectura vacios() {
		return new DatosDeLectura(null, null, null, null, null, null, null);
	}

	/** Lo mismo, con la zona del caso, sus metas y sus actividades. */
	public DatosDeLectura conSeguimiento(ZonaDelCaso zona, List<Meta> metasDelCaso, List<Actividad> actividadesDelCaso) {
		return new DatosDeLectura(porSesion, profesionales, versionesDelPlan, sesionesPlanificadas, autorizaciones,
				adjuntos, turnos, zona, metasDelCaso, actividadesDelCaso);
	}

	/**
	 * La zona y el lado del caso, como nombres de {@code ZonaCorporal} y {@code LadoDelCaso}.
	 *
	 * @param zona        {@code RODILLA}, {@code LUMBAR}, ...
	 * @param lateralidad {@code IZQUIERDA}, {@code DERECHA}, {@code BILATERAL}, {@code NO_APLICA} o
	 *                    {@code null}
	 */
	public record ZonaDelCaso(String zona, String lateralidad) {
	}

	/**
	 * Una meta viva del caso para una medida y un lado.
	 *
	 * @param lateralidad {@code IZQUIERDA}, {@code DERECHA} o {@code NO_APLICA}
	 */
	public record Meta(long definicionId, String lateralidad, BigDecimal valor, LocalDate fechaObjetivo) {
	}

	/**
	 * Una actividad del caso con sus valores de 0 a 10 por sesion cerrada.
	 *
	 * @param valores valor por id de sesion
	 */
	public record Actividad(long actividadId, String nombre, int orden, Map<Long, Integer> valores) {

		public Actividad {
			valores = valores == null ? Map.of() : Map.copyOf(valores);
		}
	}

	/**
	 * Lo que {@link DatosDelCaso.Sesion} no trae.
	 *
	 * @param lateralidad {@code IZQUIERDA}, {@code DERECHA}, {@code BILATERAL}, {@code NO_APLICA} o
	 *                    {@code null}: el lado del dolor
	 */
	public record SesionAmpliada(
			Integer numero,
			Long profesionalMembershipId,
			String lateralidad,
			String indicaciones,
			String notaDeCierre) {
	}

	/** Una version del plan del caso. */
	public record VersionDelPlan(
			int numero,
			LocalDate fecha,
			Integer frecuenciaSemanal,
			Integer duracionSemanas,
			String motivo) {
	}

	/**
	 * Una autorizacion atada al caso.
	 *
	 * @param nombre como se la nombra; {@code null} si no hay nombre a mano
	 * @param saldo  las que quedan; {@code null} si no tiene tope
	 */
	public record Autorizacion(String nombre, Integer saldo) {
	}

	/**
	 * Un adjunto de la historia.
	 *
	 * @param declarado lo aporto el paciente ({@code DECLARADO})
	 */
	public record Adjunto(LocalDate fecha, Instant subidoEn, String titulo, boolean declarado) {
	}

	/**
	 * Un turno del caso con su hora.
	 *
	 * @param estado      {@code RESERVADO}, {@code CONFIRMADO}, {@code CANCELADO} o {@code AUSENTE}
	 * @param conElActor  el profesional del turno es quien mira la pantalla
	 */
	public record TurnoAgendado(
			LocalDate fecha, LocalTime hora, String estado, String profesionalNombre, boolean conElActor) {
	}
}
