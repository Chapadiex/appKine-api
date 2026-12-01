package com.akine.scheduling.domain;

/**
 * Desde donde se inicio una reserva (TURNO - Tecnico §2).
 *
 * <p><b>Solo trazabilidad.</b> Ninguna regla de negocio lo mira: el punto de entrada determina que
 * datos ya se conocen, nunca que validaciones aplican. Si alguna vez un {@code if} pregunta por este
 * enum para decidir si un turno se puede reservar, se rompio el principio del flujo unico.
 */
public enum OrigenDeTurno {

	AGENDA,
	DISPONIBILIDAD,
	PACIENTE,
	CASO,
	PLAN,
	PROFESIONAL,
	SESION,
	LISTA_DE_ESPERA,
	TURNO_ANTERIOR,
	/**
	 * Reservado por el propio paciente desde el portal (30/11/2026). Distinto de {@link #PACIENTE},
	 * que es recepcion reservando desde la ficha de la persona. Ademas de trazabilidad, el portal lo
	 * usa para contar su propio tope de turnos futuros: es la unica lectura fuera de la reserva.
	 */
	PORTAL
}
