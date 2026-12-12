package com.akine.encounter.domain.evolucion;

import com.akine.encounter.domain.evolucion.LecturaDelCaso.ClaveParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.Estado;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Las marcas del seguimiento de los pacientes de un profesional (asistente). No agregan reglas:
 * leen lo que ya calcularon {@link ReglasDeEvolucion} (hallazgos de adherencia y frecuencia) y
 * {@link ReglasDeLectura} (cambio del dolor D5, "Para hoy" D6). Describen, no aconsejan.
 */
public final class MarcasDeSeguimiento {

	/** Dias sin una sesion presente para marcar el caso. */
	public static final int DIAS_SIN_SESIONES = 14;

	/** Lo que se marca de un caso activo. */
	public enum Marca {
		/** El cambio del dolor (D5) es SIN_CAMBIO, EMPEORA o MEJORA sin llegar a la referencia. */
		SIN_MEJORA_DE_DOLOR,
		/** Sesiones por semana por debajo de la frecuencia del plan. */
		FRECUENCIA_BAJO_PLAN,
		/** Inasistencias por encima del umbral de adherencia. */
		BAJA_ADHERENCIA,
		/** "Reevaluar hoy" de D6. */
		REEVALUACION_PENDIENTE,
		/** Alguna autorizacion del caso con 3 o menos restantes. */
		AUTORIZACIONES_POR_AGOTARSE,
		/** Ninguna sesion presente en los ultimos 14 dias. */
		SIN_SESIONES_14_DIAS
	}

	private static final Set<Estado> SIN_MEJORA = EnumSet.of(Estado.SIN_CAMBIO, Estado.EMPEORA, Estado.MEJORA);

	private MarcasDeSeguimiento() {
	}

	/**
	 * @param abiertoEl el dia en que se abrio el caso: sin sesiones presentes, cuenta desde ahi
	 */
	public static List<Marca> de(
			LecturaDelCaso lectura, AnalisisDeEvolucion analisis, LocalDate abiertoEl, LocalDate hoy) {
		List<Marca> marcas = new ArrayList<>();
		LecturaDelCaso.CambioDelDolor dolor = lectura.cambioDelDolor();
		if (dolor != null && SIN_MEJORA.contains(dolor.estado())
				&& dolor.sesiones() >= ReglasDeLectura.MINIMO_PARA_EL_CAMBIO) {
			marcas.add(Marca.SIN_MEJORA_DE_DOLOR);
		}
		if (tiene(analisis, CodigoDeHallazgo.FRECUENCIA_BAJO_PLAN)) {
			marcas.add(Marca.FRECUENCIA_BAJO_PLAN);
		}
		if (tiene(analisis, CodigoDeHallazgo.BAJA_ADHERENCIA)) {
			marcas.add(Marca.BAJA_ADHERENCIA);
		}
		if (item(lectura, ClaveParaHoy.REEVALUAR) != null) {
			marcas.add(Marca.REEVALUACION_PENDIENTE);
		}
		Integer restantes = autorizacionesRestantes(lectura);
		if (restantes != null && lectura.paraHoy().stream()
				.anyMatch(i -> ClaveParaHoy.AUTORIZACIONES.name().equals(i.clave()) && i.requiereAccion())) {
			marcas.add(Marca.AUTORIZACIONES_POR_AGOTARSE);
		}
		Integer dias = diasSinSesiones(lectura, abiertoEl, hoy);
		if (dias != null && dias >= DIAS_SIN_SESIONES) {
			marcas.add(Marca.SIN_SESIONES_14_DIAS);
		}
		return marcas;
	}

	/** El primer item de esa clave de "Para hoy", o {@code null}. */
	public static ItemParaHoy item(LecturaDelCaso lectura, ClaveParaHoy clave) {
		return lectura.paraHoy().stream().filter(i -> clave.name().equals(i.clave())).findFirst().orElse(null);
	}

	/** Las restantes de la autorizacion del caso con menos saldo; {@code null} si no hay ninguna con tope. */
	public static Integer autorizacionesRestantes(LecturaDelCaso lectura) {
		return lectura.paraHoy().stream()
				.filter(i -> ClaveParaHoy.AUTORIZACIONES.name().equals(i.clave()) && i.valor() != null)
				.map(ItemParaHoy::valor)
				.min(Integer::compare)
				.orElse(null);
	}

	/** La fecha de la ultima sesion presente, o {@code null}. */
	public static LocalDate ultimaPresente(LecturaDelCaso lectura) {
		return lectura.sesiones().stream().filter(SesionLeida::presente).map(SesionLeida::fecha)
				.reduce((a, b) -> b).orElse(null);
	}

	/** Dias desde la ultima sesion presente, o desde la apertura si no hubo ninguna. */
	public static Integer diasSinSesiones(LecturaDelCaso lectura, LocalDate abiertoEl, LocalDate hoy) {
		LocalDate desde = ultimaPresente(lectura);
		if (desde == null) {
			desde = abiertoEl;
		}
		return desde == null ? null : (int) ChronoUnit.DAYS.between(desde, hoy);
	}

	private static boolean tiene(AnalisisDeEvolucion analisis, CodigoDeHallazgo codigo) {
		return analisis.hallazgos().stream().anyMatch(h -> h.codigo() == codigo);
	}
}
