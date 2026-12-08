package com.akine.billing.domain.exception;

import java.time.LocalDate;

/**
 * La atencion individual se cobraria como particular y su practica no tiene arancel cargado
 * (V83). <b>409</b> {@code practica-sin-arancel}.
 *
 * <p>Reemplaza a {@code oferta-sin-precio} para las individuales: el turno es de una practica y el
 * precio particular es el arancel de esa practica, no el precio de la oferta. Toda prestacion
 * cerrada genera deuda (DP-17), asi que el cierre se bloquea hasta cargar el arancel en Coberturas.
 * La lanza el devengo antes de numerar (cuando {@code encounter} pregunta si hace falta precio) y,
 * como red, al devengar: en los dos casos revierte el cierre entero.
 */
public class PracticaSinArancelException extends RuntimeException {

	private final Long practicaId;
	private final LocalDate dia;

	/** @param practicaId nulo si la atencion no informa practica que cobrar */
	public PracticaSinArancelException(Long practicaId, LocalDate dia) {
		super(practicaId == null
				? "La atencion no informa una practica que cobrar"
				: "La practica " + practicaId + " no tiene arancel cargado el " + dia);
		this.practicaId = practicaId;
		this.dia = dia;
	}

	public Long getPracticaId() {
		return practicaId;
	}

	public LocalDate getDia() {
		return dia;
	}
}
