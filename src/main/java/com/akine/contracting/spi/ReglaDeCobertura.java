package com.akine.contracting.spi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Una regla de cobertura tal como la lee quien resuelve: cuanto paga una obra social, y sobre que.
 *
 * <p>{@code planId}, {@code servicioId}, {@code practicaId} y {@code consultorioId} en {@code null}
 * son comodines: todos los planes, todas las practicas, todas las sedes. Desde V76 el arancel es de
 * la practica y las reglas nuevas no llevan servicio; las anteriores que lo tienen siguen valiendo
 * solo para las practicas de ese servicio.
 *
 * @param valor         porcentaje (0 a 100) o monto fijo; {@code null} en TOTAL y NO_CUBRE
 * @param vigenciaHasta ultimo dia en que se aplica, INCLUSIVE. {@code null} = sin fin
 */
public record ReglaDeCobertura(
		long id,
		Long planId,
		Long servicioId,
		Long practicaId,
		Long consultorioId,
		TipoDeCobertura tipo,
		BigDecimal valor,
		LocalDate vigenciaDesde,
		LocalDate vigenciaHasta) {

	private static final int PUNTOS_PLAN = 8;
	private static final int PUNTOS_PRACTICA = 4;
	private static final int PUNTOS_SEDE = 2;
	private static final int PUNTOS_SERVICIO = 1;

	/**
	 * Que tan especifica es: plan 8 + practica 4 + sede 2 + servicio 1. El orden entre plan,
	 * practica y sede es el de siempre; el servicio solo desempata una regla anterior a V76 contra
	 * una general sin servicio. Cada combinacion de campos da un puntaje distinto, asi que dos
	 * reglas vigentes que coinciden nunca empatan salvo que sean de la misma combinacion, y eso se
	 * impide al guardar.
	 */
	public int puntaje() {
		return (planId == null ? 0 : PUNTOS_PLAN)
				+ (practicaId == null ? 0 : PUNTOS_PRACTICA)
				+ (consultorioId == null ? 0 : PUNTOS_SEDE)
				+ (servicioId == null ? 0 : PUNTOS_SERVICIO);
	}

	/** Sin plan, practica ni sede: la regla general de la obra social (tenga o no servicio). */
	public boolean esGeneral() {
		return planId == null && practicaId == null && consultorioId == null;
	}

	public boolean vigenteEl(LocalDate fecha) {
		return !fecha.isBefore(vigenciaDesde)
				&& (vigenciaHasta == null || !fecha.isAfter(vigenciaHasta));
	}

	/** Un campo vacio en la regla coincide con cualquier valor. */
	public boolean coincideCon(Long plan, Long servicio, long practica, Long consultorio) {
		return (servicioId == null || servicioId.equals(servicio))
				&& (planId == null || planId.equals(plan))
				&& (practicaId == null || practicaId == practica)
				&& (consultorioId == null || consultorioId.equals(consultorio));
	}

	/** Si es de la misma combinacion (plan, servicio, practica, sede) que la otra. */
	public boolean mismaCombinacionQue(Long plan, Long servicio, Long practica, Long consultorio) {
		return Objects.equals(servicioId, servicio)
				&& Objects.equals(planId, plan)
				&& Objects.equals(practicaId, practica)
				&& Objects.equals(consultorioId, consultorio);
	}
}
