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
		this(turnoId, "La atencion del turno " + turnoId + " ya se cerro: la practica no se puede cambiar");
	}

	private TurnoConAtencionCerradaException(long turnoId, String mensaje) {
		super(mensaje);
		this.turnoId = turnoId;
	}

	/**
	 * El turno ya se cobro (prepago o cobro desde el panel del turno): lo cobrado responde a la
	 * practica del turno y cambiarla dejaria el cobro contando otra prestacion (08/12/2026).
	 */
	public static TurnoConAtencionCerradaException cobrado(long turnoId) {
		return new TurnoConAtencionCerradaException(turnoId,
				"El turno " + turnoId + " ya se cobro: la practica no se puede cambiar");
	}

	public long getTurnoId() {
		return turnoId;
	}
}
