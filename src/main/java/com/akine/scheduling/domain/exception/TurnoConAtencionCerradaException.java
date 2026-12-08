package com.akine.scheduling.domain.exception;

/**
 * La atencion del turno ya se cerro y por eso no se le puede cambiar la practica. <b>409.</b>
 *
 * <p>Al cerrar, la atencion congelo lo que se cobra con la practica del turno: cambiarla despues dejaria
 * la deuda contando una prestacion y el turno otra. Mientras la atencion siga abierta, el cambio entra.
 */
public class TurnoConAtencionCerradaException extends RuntimeException {

	private final long turnoId;

	public TurnoConAtencionCerradaException(long turnoId) {
		super("La atencion del turno " + turnoId + " ya se cerro: la practica no se puede cambiar");
		this.turnoId = turnoId;
	}

	public long getTurnoId() {
		return turnoId;
	}
}
