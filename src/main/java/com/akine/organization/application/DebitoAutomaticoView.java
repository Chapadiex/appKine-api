package com.akine.organization.application;

import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.EstadoDeDebito;
import com.akine.organization.domain.EstadoDeIntento;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * El debito automatico del centro como lo muestra Suscripcion (01/12/2026, diseno §7).
 *
 * @param montoPendienteArs monto nuevo que todavia no se pudo fijar en Mercado Pago, o nulo
 * @param proximoCobro      lo que informa Mercado Pago, o nulo si no respondio
 * @param ultimoCobroRechazado el cobro mas reciente se rechazo: la pantalla dice que revise el medio de pago
 */
public record DebitoAutomaticoView(UUID referencia, EstadoDeDebito estado, BigDecimal montoArs, BigDecimal montoUsd,
		BigDecimal montoPendienteArs, String emailPagador, String initPoint, Instant proximoCobro,
		Instant autorizadoEn, boolean ultimoCobroRechazado, boolean conProblema, List<CobroDelDebito> ultimosCobros) {

	public DebitoAutomaticoView {
		ultimosCobros = List.copyOf(ultimosCobros);
	}

	/** Un cobro mensual del debito, el mas nuevo primero. */
	public record CobroDelDebito(Instant fecha, BigDecimal monto, EstadoDeIntento estado) {
	}

	static DebitoAutomaticoView de(DebitoAutomatico debito, Instant proximoCobro, List<CobroDelDebito> cobros,
			Instant ahora) {
		boolean rechazado = !cobros.isEmpty() && cobros.getFirst().estado() == EstadoDeIntento.RECHAZADO;
		return new DebitoAutomaticoView(debito.getReferencia(), debito.getEstado(), debito.getMontoArs(),
				debito.getMontoUsd(), debito.getMontoPendienteArs(), debito.getEmailPagador(),
				debito.getEstado() == EstadoDeDebito.PENDIENTE ? debito.getInitPoint() : null, proximoCobro,
				debito.getAutorizadoEn(), rechazado, debito.conProblema(ahora), cobros);
	}
}
