package com.akine.organization.application;

import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Un intento de pago como lo ve la bandeja de la plataforma (27/11/2026, spec §8). */
public record IntentoDePagoDePlataformaView(
		UUID referencia,
		long organizationId,
		String nombreCentro,
		EstadoDeIntento estado,
		String planCode,
		int meses,
		BigDecimal totalUsd,
		BigDecimal arsPorUsd,
		BigDecimal total,
		String moneda,
		String motivoRevision,
		String pagoMpId,
		String estadoMp,
		Long cobroId,
		Instant creadoEn,
		Instant resueltoEn) {

	static IntentoDePagoDePlataformaView de(IntentoDePago i, String nombreCentro, Instant ahora) {
		return new IntentoDePagoDePlataformaView(i.getReferencia(), i.getOrganizationId(), nombreCentro,
				i.estadoEfectivo(ahora), i.getPlanCode(), i.getMeses(), i.getTotalUsd(), i.getArsPorUsd(), i.getTotal(),
				i.getMoneda(),
				i.getMotivoRevision(), i.getPagoMpId(), i.getEstadoMp(), i.getCobroId(), i.getCreatedAt(),
				i.getResueltoEn());
	}
}
