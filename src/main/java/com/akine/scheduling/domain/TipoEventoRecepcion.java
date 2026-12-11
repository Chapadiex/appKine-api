package com.akine.scheduling.domain;

/**
 * Que transicion registra un {@link RecepcionEvento}.
 *
 * <p>Existe aparte del estado destino por la misma razon que {@link TipoEventoTurno}:
 * {@code VALIDACION} y {@code PARTICULAR} pueden terminar las dos en {@code VALIDADA}, y son dos
 * hechos distintos —uno lo calculo el servidor, el otro lo decidio el operador—.
 */
public enum TipoEventoRecepcion {

	/** La persona llego (check-in en el mostrador). Su estado anterior es {@code null}. */
	LLEGADA,

	/** El servidor valido la cobertura y la documentacion: VALIDADA u OBSERVADA. */
	VALIDACION,

	/** El operador decidio atender como Particular, con motivo (RF-M13-005). */
	PARTICULAR,

	/** Paso a la sala de espera. */
	ESPERA,

	/** La llamaron. */
	LLAMADO,

	/** Se anulo un check-in hecho por error. */
	ANULACION,

	/** El turno se cancelo con la recepcion abierta. */
	CIERRE_POR_CANCELACION,

	/** La persona se retiro sin ser atendida, con motivo obligatorio (U-21). */
	RETIRO,

	/**
	 * Llegada implicita: nadie la marco en el mostrador y la registro el inicio de la atencion
	 * ({@link OrigenLlegada#AL_INICIAR_ATENCION}). Tambien tiene estado anterior {@code null}.
	 */
	LLEGADA_AL_INICIAR,

	/** El profesional abrio la Sesion del turno: la recepcion pasa a {@code PASO_A_ATENCION}. */
	INICIO_DE_ATENCION
}
