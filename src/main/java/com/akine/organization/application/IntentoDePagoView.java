package com.akine.organization.application;

import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Un intento de pago como lo ve el centro (spec §5, §6.4).
 *
 * @param intentoId        la referencia publica del intento
 * @param montoMensualUsd  lo contratado por mes, en dolares
 * @param total            lo que se cobra, en pesos ({@code totalUsd x arsPorUsd})
 * @param estado           estado efectivo: un CREADO vencido se informa VENCIDO
 * @param detalleEstadoMp  lo ultimo que dijo Mercado Pago (o por que no se pudo crear la preferencia)
 */
public record IntentoDePagoView(
		UUID intentoId,
		EstadoDeIntento estado,
		String planCode,
		Set<Servicio> servicios,
		Set<Adicional> adicionales,
		int meses,
		BigDecimal montoMensualUsd,
		BigDecimal porcentajeDescuento,
		BigDecimal totalUsd,
		BigDecimal arsPorUsd,
		BigDecimal total,
		String moneda,
		String initPoint,
		String detalleEstadoMp,
		Long cobroId,
		Instant creadoEn,
		Instant expiraEn,
		Instant resueltoEn) {

	public IntentoDePagoView {
		servicios = Set.copyOf(servicios);
		adicionales = Set.copyOf(adicionales);
	}

	static IntentoDePagoView de(IntentoDePago intento, Instant ahora) {
		return new IntentoDePagoView(intento.getReferencia(), intento.estadoEfectivo(ahora), intento.getPlanCode(),
				intento.getServicios(), intento.getAdicionales(), intento.getMeses(), intento.getMontoMensualUsd(),
				intento.getPorcentajeDescuento(), intento.getTotalUsd(), intento.getArsPorUsd(), intento.getTotal(), intento.getMoneda(), intento.getInitPoint(),
				intento.getDetalleEstadoMp(), intento.getCobroId(), intento.getCreatedAt(), intento.getExpiraEn(),
				intento.getResueltoEn());
	}
}
