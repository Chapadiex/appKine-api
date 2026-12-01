package com.akine.scheduling.domain.exception;

import java.math.BigDecimal;

/**
 * El centro exige cobrar antes de atender y el turno no tiene anticipo (RQ-REC-04). Se resuelve
 * cobrando, o pidiendo la excepcion con motivo quien administra la sede.
 */
public class CobroPrevioPendienteException extends RuntimeException {

	private final long turnoId;
	private final BigDecimal importeSugerido;
	private final String moneda;

	public CobroPrevioPendienteException(long turnoId, BigDecimal importeSugerido, String moneda) {
		super("El centro cobra antes de atender y el turno " + turnoId + " todavia no tiene cobro");
		this.turnoId = turnoId;
		this.importeSugerido = importeSugerido;
		this.moneda = moneda;
	}

	public long getTurnoId() {
		return turnoId;
	}

	public BigDecimal getImporteSugerido() {
		return importeSugerido;
	}

	public String getMoneda() {
		return moneda;
	}
}
