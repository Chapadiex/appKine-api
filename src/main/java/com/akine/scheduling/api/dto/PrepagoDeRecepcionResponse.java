package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.PrepagoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/** El estado del prepago de una recepcion (AKINE E-6, DP-06 / ADR-0013). */
@Schema(
		name = "PrepagoDeRecepcion",
		description = "Prepago de la recepcion: se calcula al leer con la politica de la oferta y "
				+ "el anticipo registrado en billing. PENDIENTE es una ALERTA: nunca impide pasar "
				+ "a espera, atender ni cerrar la sesion (DP-06).")
public record PrepagoDeRecepcionResponse(

		// CUIDADO: lista escrita a mano, con las constantes de PrepagoView.
		@Schema(
				description = "`NO_EXIGIDO` (el centro no cobra antes de atender, el paciente no "
						+ "paga nada o la recepcion esta anulada o cerrada), `PENDIENTE` (lo exige "
						+ "y no hay anticipo) o `REGISTRADO` (hay un anticipo vigente con este turnoId).",
				allowableValues = {PrepagoView.NO_EXIGIDO, PrepagoView.PENDIENTE, PrepagoView.REGISTRADO},
				example = "PENDIENTE")
		String estado,

		@Schema(description = "Lo que le toca pagar al paciente: el precio particular o, validada "
				+ "con cobertura, el coseguro. Viaja cuando esta PENDIENTE y tambien en NO_EXIGIDO "
				+ "si el centro tiene el cobro previo apagado y el paciente ya llego: ahi es "
				+ "informativo. El importe lo decide quien cobra.", example = "8500.00")
		BigDecimal importeSugerido,

		@Schema(description = "Moneda ISO 4217 del importe sugerido o del anticipo", example = "ARS")
		String moneda,

		@Schema(description = "El anticipo (cobro) registrado, cuando esta REGISTRADO", example = "88")
		Long cobroId,

		@Schema(description = "Lo que se cobro como anticipo", example = "8500.00")
		BigDecimal importe,

		@Schema(description = "Lo que el anticipo todavia no imputo ni reintegro. Al cerrar la "
				+ "sesion se imputa solo a la deuda del paciente", example = "8500.00")
		BigDecimal saldoAFavor,

		@Schema(description = "Que se cobra, junto con el importe sugerido: `PARTICULAR` (precio del centro) "
				+ "o `COSEGURO` (precio del centro menos lo que paga la obra social, cotizado con "
				+ "la cobertura validada en la recepcion).",
				allowableValues = {PrepagoView.PARTICULAR, PrepagoView.COSEGURO},
				example = "COSEGURO")
		String concepto,

		@Schema(description = "El centro exige el cobro y todavia falta: pasar a la sala de espera "
				+ "responde 409 `cobro-previo-pendiente`.", example = "false",
				requiredMode = Schema.RequiredMode.REQUIRED)
		boolean obligatorio) {

	public static PrepagoDeRecepcionResponse de(PrepagoView vista) {
		return vista == null ? null : new PrepagoDeRecepcionResponse(
				vista.estado(), vista.importeSugerido(), vista.moneda(), vista.cobroId(),
				vista.importe(), vista.saldoAFavor(), vista.concepto(), vista.obligatorio());
	}
}
