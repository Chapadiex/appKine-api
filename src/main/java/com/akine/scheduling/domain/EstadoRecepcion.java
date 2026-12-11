package com.akine.scheduling.domain;

/**
 * Estados de la RECEPCION de un turno (M13, DP-16).
 *
 * <p>DP-05 separa tres maquinas: Turno es la reserva, Recepcion es llegada, validacion
 * administrativa, espera y llamado, y Sesion es la atencion. <b>Ningun estado de aca prueba que
 * la prestacion ocurrio</b>: {@code LLAMADA} no es "atendido", y la Sesion se puede abrir con la
 * recepcion en cualquier estado, o sin recepcion.
 *
 * <pre>
 *   (nada)    --llegada-->      LLEGO
 *   LLEGO     --validar-->      VALIDADA | OBSERVADA
 *   OBSERVADA --validar-->      VALIDADA | OBSERVADA   (revalidar: trajo la orden)
 *   LLEGO     --particular-->   VALIDADA               (modalidad PARTICULAR, con motivo)
 *   OBSERVADA --particular-->   VALIDADA
 *   VALIDADA  --espera-->       EN_ESPERA
 *   OBSERVADA --espera-->       EN_ESPERA              (la observacion advierte, no bloquea)
 *   EN_ESPERA --llamar-->       LLAMADA
 *   abierta   --anular-->       ANULADA                (check-in por error: la llegada no vale)
 *   abierta   --cancelacion del turno--> CERRADA       (la llegada SI vale)
 *   LLEGO | EN_ESPERA --retiro-->  RETIRADO            (se fue sin ser atendido, con motivo; U-21)
 *   EN_ESPERA --particular-->   EN_ESPERA              (cambia la modalidad, no sale de la sala; U-21)
 *   abierta   --inicio de la atencion--> PASO_A_ATENCION (el profesional abrio la Sesion del turno)
 *   (nada)    --inicio de la atencion--> LLEGO -> VALIDADA | OBSERVADA -> PASO_A_ATENCION
 *                                        (llegada implicita: nadie la marco en el mostrador)
 *   PASO_A_ATENCION sin modalidad --validar | particular--> PASO_A_ATENCION
 *                                        (el mostrador revisa despues la cobertura que falto)
 * </pre>
 */
public enum EstadoRecepcion {

	/** La persona llego. Todavia no se resolvio como se atiende. */
	LLEGO,

	/** Se sabe como se atiende: con cobertura elegible o como Particular. */
	VALIDADA,

	/** La validacion encontro algo: falta orden, no hay cobertura aplicable, etc. No bloquea. */
	OBSERVADA,

	/** En la sala, esperando que la llamen. */
	EN_ESPERA,

	/** La llamaron. Es el ultimo paso de la recepcion; lo que sigue es la Sesion. */
	LLAMADA,

	/** El check-in fue un error y se anulo. Terminal; la fila queda como historia. */
	ANULADA,

	/** El turno se cancelo con la persona presente. Terminal; la llegada consta. */
	CERRADA,

	/**
	 * La persona se retiro sin ser atendida (U-21, DP-43). Terminal y con motivo. La llegada consta
	 * y el turno no cambia: que se haya ido es un hecho de la recepcion, no de la reserva.
	 */
	RETIRADO,

	/**
	 * El profesional abrio la Sesion del turno: la recepcion termino porque la persona paso a ser
	 * atendida. Terminal; la llegada consta. Lo pone {@code SesionService.iniciar}, nunca el
	 * mostrador.
	 *
	 * <p><b>No prueba que la prestacion ocurrio</b> (DP-05): dice que la recepcion entrego a la
	 * persona a la atencion. La prueba sigue siendo la Sesion cerrada. Por eso se llama asi y no
	 * {@code ATENDIDA}, que en la agenda ({@code estadoOperativo}) significa Sesion cerrada.
	 *
	 * <p>Sin modalidad, la cobertura quedo sin resolver: el mostrador todavia la puede validar o
	 * resolver como Particular, y el estado no cambia (ver {@code Recepcion#pendienteDeValidar}).
	 */
	PASO_A_ATENCION;

	/**
	 * {@code true} mientras la recepcion no termino: todo salvo ANULADA, CERRADA, RETIRADO y
	 * PASO_A_ATENCION.
	 */
	public boolean estaAbierta() {
		return this != ANULADA && this != CERRADA && this != RETIRADO && this != PASO_A_ATENCION;
	}

	/**
	 * {@code true} si la persona sigue en el circuito del dia: abierta, o ya en la atencion. Un
	 * check-in en el mostrador no crea otra llegada y el cobro previo sigue pendiente.
	 */
	public boolean sigueEnCurso() {
		return estaAbierta() || this == PASO_A_ATENCION;
	}
}
