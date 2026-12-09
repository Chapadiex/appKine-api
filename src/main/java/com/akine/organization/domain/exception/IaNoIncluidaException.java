package com.akine.organization.domain.exception;

import com.akine.organization.spi.NivelIa;

/**
 * La plataforma solo opera la IA de un centro con IA integrada (409 {@code ia-no-incluida}). Con IA propia la
 * clave es del centro y la plataforma no la ve; sin IA no hay nada que operar.
 */
public class IaNoIncluidaException extends RuntimeException {

	private final NivelIa nivelIa;

	public IaNoIncluidaException(NivelIa nivelIa) {
		super(nivelIa == NivelIa.PROPIA
				? "El centro usa su propia cuenta de Anthropic: la plataforma no opera ni ve su credencial."
				: "El centro no tiene IA integrada: no hay nada que operar.");
		this.nivelIa = nivelIa;
	}

	public NivelIa getNivelIa() {
		return nivelIa;
	}
}
