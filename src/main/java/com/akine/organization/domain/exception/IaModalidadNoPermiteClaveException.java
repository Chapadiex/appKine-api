package com.akine.organization.domain.exception;

import com.akine.organization.spi.NivelIa;

/**
 * Solo un centro con IA propia carga, borra o prueba una clave de Anthropic (409
 * {@code ia-modalidad-no-permite-clave}). Con IA integrada la clave es de la plataforma; sin IA no hay clave que cargar.
 */
public class IaModalidadNoPermiteClaveException extends RuntimeException {

	private final NivelIa nivelIa;

	public IaModalidadNoPermiteClaveException(NivelIa nivelIa) {
		super(nivelIa == NivelIa.INTEGRADA
				? "El plan de este centro incluye la IA: la plataforma la presta con su propia clave y el centro no carga una."
				: "El centro no tiene IA contratada. Para cargar la clave de Anthropic, el plan tiene que incluir la IA propia.");
		this.nivelIa = nivelIa;
	}

	public NivelIa getNivelIa() {
		return nivelIa;
	}
}
