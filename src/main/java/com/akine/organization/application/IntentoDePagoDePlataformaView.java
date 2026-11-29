package com.akine.organization.application;

import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.OrigenDeIntento;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Un intento de pago como lo ve la bandeja de la plataforma (27/11/2026, spec §8).
 *
 * @param organizationId el centro; nulo en una compra directa que todavia no lo creo (tramo B)
 * @param nombreCentro   el del centro o, en una compra directa sin centro, el que se compro
 * @param estadoCompra   el avance de la compra directa; nulo si el intento es de un centro
 * @param causaRevision por que la compra quedo a revisar o se cerro sola; solo ALTA_FALLIDA admite reintentar
 * @param altaTrabada    compra directa en PROVISIONANDO desde hace mas de 5 minutos: se cuenta a revisar
 */
public record IntentoDePagoDePlataformaView(
		UUID referencia,
		Long organizationId,
		String nombreCentro,
		EstadoDeIntento estado,
		OrigenDeIntento origen,
		EstadoDeCompra estadoCompra,
		CausaDeRevision causaRevision,
		boolean altaTrabada,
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

	static IntentoDePagoDePlataformaView de(IntentoDePago i, String nombreCentro, CompraDirecta compra,
			Instant trabadaAntesDe, Instant ahora) {
		EstadoDeCompra estadoCompra = compra == null ? null : compra.getEstado();
		boolean trabada = estadoCompra == EstadoDeCompra.PROVISIONANDO && compra.getUpdatedAt() != null
				&& compra.getUpdatedAt().isBefore(trabadaAntesDe);
		String motivo = i.getMotivoRevision() != null || compra == null ? i.getMotivoRevision() : compra.getMotivo();
		return new IntentoDePagoDePlataformaView(i.getReferencia(), i.getOrganizationId(), nombreCentro,
				i.estadoEfectivo(ahora), i.getOrigen(), estadoCompra, compra == null ? null : compra.getCausaRevision(), trabada, i.getPlanCode(), i.getMeses(),
				i.getTotalUsd(), i.getArsPorUsd(), i.getTotal(), i.getMoneda(), motivo, i.getPagoMpId(), i.getEstadoMp(),
				i.getCobroId(), i.getCreatedAt(), i.getResueltoEn());
	}
}
