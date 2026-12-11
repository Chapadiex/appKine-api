package com.akine.scheduling.domain;

/**
 * Quien registro la llegada de una {@link Recepcion}.
 *
 * <p>Existe para que los reportes de espera y puntualidad puedan dejar afuera las llegadas que
 * nadie vio: una llegada {@link #AL_INICIAR_ATENCION} lleva la hora en que el profesional abrio la
 * atencion, no la hora en que la persona entro al centro, asi que su espera seria cero y su
 * puntualidad, inventada.
 */
public enum OrigenLlegada {

	/** Check-in en el mostrador (o por el asistente en nombre del mostrador). */
	MOSTRADOR,

	/**
	 * Implicita: el turno no tenia recepcion y el profesional inicio la atencion. La hora es la del
	 * inicio de la atencion y <b>no cuenta</b> para tiempos de espera ni puntualidad.
	 */
	AL_INICIAR_ATENCION
}
