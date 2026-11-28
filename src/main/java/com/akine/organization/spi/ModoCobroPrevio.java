package com.akine.organization.spi;

/** Que hace el centro cuando un paciente llega y todavia no pago lo que le corresponde. */
public enum ModoCobroPrevio {

	/** No se pide cobrar antes de atender: la recepcion no muestra nada. */
	APAGADO,
	/** La recepcion muestra el cobro pendiente y deja seguir. */
	AVISO,
	/** Sin el cobro no se pasa a la sala de espera, salvo excepcion con motivo. */
	OBLIGATORIO
}
