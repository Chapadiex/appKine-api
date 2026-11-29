package com.akine.organization.api.dto;

import com.akine.organization.application.IntentoDePagoDePlataformaView;
import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.OrigenDeIntento;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Un intento de pago visto desde la plataforma")
public record IntentoDePagoDePlataformaResponse(
		@Schema(description = "Referencia publica del intento") UUID referencia,
		@Schema(description = "El centro; nulo en una compra directa que todavia no lo creo", example = "7")
		Long organizationId,
		@Schema(description = "Nombre del centro; en una compra directa sin centro, el que se compro",
				example = "Centro Movimiento") String nombreCentro,
		@Schema(description = "Estado del intento") EstadoDeIntento estado,
		@Schema(description = "CENTRO: lo pago un centro existente. COMPRA: compra directa desde la landing")
		OrigenDeIntento origen,
		@Schema(description = "Avance de la compra directa (ESPERANDO_PAGO, PROVISIONANDO, LISTA, A_REVISAR, "
				+ "CERRADA); nulo si el intento es de un centro") EstadoDeCompra estadoCompra,
		@Schema(description = "Por que la compra directa quedo a revisar o se cerro sola: MONTO_DISTINTO (Mercado Pago "
				+ "informo otro monto o moneda), ALTA_FALLIDA (el pago esta bien y el centro no se pudo crear: admite "
				+ "Reintentar el alta), DEVUELTO (devuelto en Mercado Pago antes de crear el centro) o SEGUNDO_PAGO (pago "
				+ "aprobado para una compra que ya no esperaba pago). Nulo si no aplica", nullable = true)
		CausaDeRevision causaRevision,
		@Schema(description = "Compra directa creando el centro desde hace mas de 5 minutos: se cuenta a revisar y "
				+ "admite Reintentar el alta") boolean altaTrabada,
		@Schema(example = "BASE") String planCode,
		@Schema(example = "3") int meses,
		@Schema(description = "Total en dolares, congelado al crear el intento", example = "135.00") BigDecimal totalUsd,
		@Schema(description = "Tipo de cambio congelado: pesos por dolar", example = "1200.00") BigDecimal arsPorUsd,
		@Schema(description = "Total en pesos que cobra Mercado Pago, congelado al crear el intento",
				example = "162000.00") BigDecimal total,
		@Schema(example = "ARS") String moneda,
		@Schema(description = "Por que esta a revisar, o la nota con que se resolvio sin cobro") String motivoRevision,
		@Schema(description = "Id del pago en Mercado Pago") String pagoMpId,
		@Schema(description = "Ultimo estado informado por Mercado Pago") String estadoMp,
		@Schema(description = "Cobro registrado por este pago, si lo hay") Long cobroId,
		@Schema(description = "Cuando se creo") Instant creadoEn,
		@Schema(description = "Cuando se resolvio") Instant resueltoEn) {

	public static IntentoDePagoDePlataformaResponse from(IntentoDePagoDePlataformaView v) {
		return new IntentoDePagoDePlataformaResponse(v.referencia(), v.organizationId(), v.nombreCentro(),
				v.estado(), v.origen(), v.estadoCompra(), v.causaRevision(), v.altaTrabada(), v.planCode(), v.meses(), v.totalUsd(), v.arsPorUsd(), v.total(), v.moneda(), v.motivoRevision(), v.pagoMpId(),
				v.estadoMp(), v.cobroId(), v.creadoEn(), v.resueltoEn());
	}
}
