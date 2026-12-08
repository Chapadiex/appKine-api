package com.akine.encounter.domain.exception;

/**
 * La practica declarada en un tratamiento no es una tecnica. <b>400</b>.
 *
 * <p>Turno por practica (V83): el turno individual es de una practica general, que es lo que se
 * cobra; en la atencion se registran las tecnicas aplicadas, que nunca se cobran. Registrar una
 * practica como tratamiento mezclaria las dos cosas.
 */
public class PracticaNoEsTecnicaException extends RuntimeException {

	private final long practicaId;

	public PracticaNoEsTecnicaException(long practicaId) {
		super("La practica " + practicaId + " no es una tecnica: en la atencion se registran "
				+ "tecnicas, la practica que se cobra es la del turno");
		this.practicaId = practicaId;
	}

	public long getPracticaId() {
		return practicaId;
	}
}
