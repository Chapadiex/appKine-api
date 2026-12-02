package com.akine.organization.api.dto;

import com.akine.organization.application.CobroDeSuscripcionService.CobroView;
import com.akine.organization.domain.OrigenDeCobro;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Un cobro de la suscripcion registrado por la plataforma")
public record CobroDeSuscripcionResponse(
		@Schema(description = "Identificador del cobro", example = "12")
		long id,
		@Schema(description = "Desde cuando cubre, instante UTC: el vencimiento anterior si todavia no habia "
				+ "llegado, o el momento del registro", example = "2026-11-19T15:00:00Z")
		Instant periodoDesde,
		@Schema(description = "Hasta cuando cubre, instante UTC: periodoDesde mas los meses, en la zona del "
				+ "centro. Es el nuevo pagadoHasta", example = "2026-12-19T15:00:00Z")
		Instant periodoHasta,
		@Schema(description = "Meses cobrados", example = "1")
		int meses,
		@Schema(description = "Nota libre de quien lo registro", example = "Transferencia del 19/11")
		String nota,
		@Schema(description = "Cuenta de plataforma que lo registro", example = "1")
		Long registradoPor,
		@Schema(description = "Instante del registro", example = "2026-11-19T15:00:00Z")
		Instant registradoEn,
		@Schema(description = "Como llego el cobro: MANUAL, MERCADO_PAGO o DEBITO_AUTOMATICO", example = "MANUAL")
		OrigenDeCobro origen,
		@Schema(description = "Importe cobrado en pesos; nulo en los cobros manuales", example = "45000.00",
				nullable = true)
		BigDecimal total,
		@Schema(description = "El mismo importe en dolares, como se cotizo; nulo en los cobros manuales",
				example = "37.50", nullable = true)
		BigDecimal totalUsd,
		@Schema(description = "Intento de pago que lo origino; nulo en los cobros manuales", example = "7",
				nullable = true)
		Long intentoId,
		@Schema(description = "Cuando se anulo. Ausente = vigente (01/12/2026)")
		java.time.Instant anuladoEn,
		@Schema(description = "Por que se anulo", example = "Cargado por error")
		String motivoAnulacion,
		@Schema(description = "Descuento aplicado en un cobro manual, en porcentaje", example = "5")
		java.math.BigDecimal descuentoPorcentaje) {

	public static CobroDeSuscripcionResponse from(CobroView view) {
		return new CobroDeSuscripcionResponse(view.id(), view.periodoDesde(), view.periodoHasta(), view.meses(),
				view.nota(), view.registradoPor(), view.registradoEn(),
				view.origen(), view.total(), view.totalUsd(), view.intentoId(),
				view.anuladoEn(), view.motivoAnulacion(), view.descuentoPorcentaje());
	}
}
