package com.akine.organization.api.dto;

import com.akine.organization.application.IntentoDePagoView;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Schema(description = "Un intento de pago de la suscripcion con Mercado Pago")
public record IntentoDePagoResponse(
		@Schema(description = "Identificador publico del intento") UUID intentoId,
		@Schema(description = "Estado del intento. VENCIDO: se creo y no se pago en 48 h") EstadoDeIntento estado,
		@Schema(description = "Plan contratado al crear el intento", example = "BASE") String planCode,
		@Schema(description = "Servicios contratados al crear el intento") Set<Servicio> servicios,
		@Schema(description = "Adicionales contratados al crear el intento") Set<Adicional> adicionales,
		@Schema(description = "Meses que se pagan", example = "6") int meses,
		@Schema(description = "Precio mensual cotizado en dolares, IVA incluido", example = "65.00")
		BigDecimal montoMensualUsd,
		@Schema(description = "Descuento aplicado, en porcentaje", example = "10.00") BigDecimal porcentajeDescuento,
		@Schema(description = "Total en dolares, congelado al crear el intento", example = "351.00") BigDecimal totalUsd,
		@Schema(description = "Tipo de cambio congelado al crear el intento: pesos por dolar", example = "1200.00")
		BigDecimal arsPorUsd,
		@Schema(description = "Total a pagar en pesos (totalUsd x arsPorUsd), congelado al crear el intento: es lo que "
				+ "cobra Mercado Pago", example = "421200.00") BigDecimal total,
		@Schema(description = "Moneda ISO 4217", example = "ARS") String moneda,
		@Schema(description = "URL de Checkout Pro; nula si no se pudo crear la preferencia") String initPoint,
		@Schema(description = "Ultimo detalle informado por Mercado Pago") String detalleEstadoMp,
		@Schema(description = "Cobro registrado por este pago, si ya se aprobo") Long cobroId,
		@Schema(description = "Cuando se creo") Instant creadoEn,
		@Schema(description = "Hasta cuando se puede pagar") Instant expiraEn,
		@Schema(description = "Cuando termino (aprobado, rechazado)") Instant resueltoEn) {

	public static IntentoDePagoResponse from(IntentoDePagoView v) {
		return new IntentoDePagoResponse(v.intentoId(), v.estado(), v.planCode(), v.servicios(), v.adicionales(),
				v.meses(), v.montoMensualUsd(), v.porcentajeDescuento(), v.totalUsd(), v.arsPorUsd(), v.total(), v.moneda(), v.initPoint(),
				v.detalleEstadoMp(), v.cobroId(), v.creadoEn(), v.expiraEn(), v.resueltoEn());
	}
}
