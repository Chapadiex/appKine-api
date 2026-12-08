package com.akine.contracting.spi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Una regla de cobertura tal como la lee quien resuelve: cuanto paga una obra social, y sobre que.
 *
 * <p>{@code planId}, {@code practicaId} y {@code consultorioId} en {@code null} son comodines: todos
 * los planes, todas las practicas, todas las sedes. Desde V83 la regla ya no lleva servicio: el
 * turno es de una practica y el arancel es de la practica.
 *
 * @param valor         porcentaje (0 a 100) o monto fijo; {@code null} en TOTAL y NO_CUBRE
 * @param vigenciaHasta ultimo dia en que se aplica, INCLUSIVE. {@code null} = sin fin
 */
public record ReglaDeCobertura(
		long id,
		Long planId,
		Long practicaId,
		Long consultorioId,
		TipoDeCobertura tipo,
		BigDecimal valor,
		LocalDate vigenciaDesde,
		LocalDate vigenciaHasta) {

	private static final int PUNTOS_PLAN = 4;
	private static final int PUNTOS_PRACTICA = 2;
	private static final int PUNTOS_SEDE = 1;

	/**
	 * Que tan especifica es: plan 4 + practica 2 + sede 1. Cada combinacion de campos da un puntaje
	 * distinto, asi que dos reglas vigentes que coinciden nunca empatan salvo que sean de la misma
	 * combinacion, y eso se impide al guardar.
	 */
	public int puntaje() {
		return (planId == null ? 0 : PUNTOS_PLAN)
				+ (practicaId == null ? 0 : PUNTOS_PRACTICA)
				+ (consultorioId == null ? 0 : PUNTOS_SEDE);
	}

	/** Sin plan, practica ni sede: la regla general de la obra social. */
	public boolean esGeneral() {
		return planId == null && practicaId == null && consultorioId == null;
	}

	public boolean vigenteEl(LocalDate fecha) {
		return !fecha.isBefore(vigenciaDesde)
				&& (vigenciaHasta == null || !fecha.isAfter(vigenciaHasta));
	}

	/** Un campo vacio en la regla coincide con cualquier valor. */
	public boolean coincideCon(Long plan, long practica, Long consultorio) {
		return (planId == null || planId.equals(plan))
				&& (practicaId == null || practicaId == practica)
				&& (consultorioId == null || consultorioId.equals(consultorio));
	}

	/** Si es de la misma combinacion (plan, practica, sede) que la otra. */
	public boolean mismaCombinacionQue(Long plan, Long practica, Long consultorio) {
		return Objects.equals(planId, plan)
				&& Objects.equals(practicaId, practica)
				&& Objects.equals(consultorioId, consultorio);
	}
}
