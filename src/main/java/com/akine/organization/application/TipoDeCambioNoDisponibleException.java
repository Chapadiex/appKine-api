package com.akine.organization.application;

/**
 * La fuente del tipo de cambio no respondio, respondio algo que no se entiende o esta apagada en
 * este despliegue (503). No es un error del cliente: el tipo de cambio se puede cargar a mano.
 */
public class TipoDeCambioNoDisponibleException extends RuntimeException {

	/** Segundos sugeridos para reintentar. */
	public static final int SEGUNDOS_PARA_REINTENTAR = 60;

	public TipoDeCambioNoDisponibleException(String motivo) {
		super(motivo);
	}

	public TipoDeCambioNoDisponibleException(String motivo, Throwable causa) {
		super(motivo, causa);
	}
}
