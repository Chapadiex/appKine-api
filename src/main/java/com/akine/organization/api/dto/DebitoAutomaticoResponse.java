package com.akine.organization.api.dto;

import com.akine.organization.application.DebitoAutomaticoView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Debito automatico vivo de la suscripcion (01/12/2026)")
public record DebitoAutomaticoResponse(
		@Schema(description = "Identificador publico del debito") UUID referencia,
		@Schema(description = "PENDIENTE (falta autorizar en Mercado Pago), AUTORIZADO o PAUSADO",
				allowableValues = {"PENDIENTE", "AUTORIZADO", "PAUSADO"}) String estado,
		@Schema(description = "Monto mensual que cobra Mercado Pago, en pesos", example = "45000.00") BigDecimal montoArs,
		@Schema(description = "El mismo monto en dolares, como se cotizo", example = "36.45") BigDecimal montoUsd,
		@Schema(description = "Monto nuevo que todavia no se pudo fijar en Mercado Pago; nulo si esta al dia")
		BigDecimal montoPendienteArs,
		@Schema(description = "Correo de la cuenta de Mercado Pago que paga") String emailPagador,
		@Schema(description = "URL para retomar la autorizacion; solo en PENDIENTE") String initPoint,
		@Schema(description = "Proximo cobro segun Mercado Pago; nulo si no respondio") Instant proximoCobro,
		@Schema(description = "Cuando lo autorizo el centro") Instant autorizadoEn,
		@Schema(description = "El cobro mas reciente se rechazo: revisar el medio de pago") boolean ultimoCobroRechazado,
		@Schema(description = "Monto sin fijar hace mas de 24 h o cancelacion trabada") boolean conProblema,
		@Schema(description = "Ultimos cobros del debito, el mas nuevo primero") List<Cobro> ultimosCobros) {

	@Schema(name = "CobroDelDebitoAutomatico", description = "Un cobro mensual del debito")
	public record Cobro(Instant fecha, BigDecimal monto,
			@Schema(description = "Estado del intento: APROBADO, RECHAZADO, PENDIENTE, A_REVISAR, DEVUELTO") String estado) {
	}

	public static DebitoAutomaticoResponse from(DebitoAutomaticoView v) {
		return new DebitoAutomaticoResponse(v.referencia(), v.estado().name(), v.montoArs(), v.montoUsd(),
				v.montoPendienteArs(), v.emailPagador(), v.initPoint(), v.proximoCobro(), v.autorizadoEn(),
				v.ultimoCobroRechazado(), v.conProblema(),
				v.ultimosCobros().stream().map(c -> new Cobro(c.fecha(), c.monto(), c.estado().name())).toList());
	}
}
