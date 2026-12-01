package com.akine.organization.api.dto;

import com.akine.organization.application.CompraDirectaService.EstadoDeCompraView;
import com.akine.organization.application.EstadoPublicoDeCompra;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Estado de una compra directa para la pagina publica de resultado. Sin datos del "
		+ "comprador salvo el correo enmascarado")
public record EstadoDeCompraResponse(
		@Schema(description = "Referencia publica de la compra") UUID referencia,
		@Schema(description = "ESPERANDO_PAGO, PAGO_PENDIENTE (efectivo sin acreditar), RECHAZADO, PROVISIONANDO "
				+ "(creando el centro), LISTA (se envio la invitacion), A_REVISAR (AKINE lo revisa y escribe) o "
				+ "VENCIDA (sin pago, o referencia inexistente)") EstadoPublicoDeCompra estado,
		@Schema(description = "Correo del comprador enmascarado; nulo si la referencia no existe",
				example = "a•••@centro.com") String emailEnmascarado) {

	public static EstadoDeCompraResponse from(EstadoDeCompraView v) {
		return new EstadoDeCompraResponse(v.referencia(), v.estado(), v.emailEnmascarado());
	}
}
