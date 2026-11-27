package com.akine.organization.application;

import java.time.Instant;

/**
 * Valida la firma {@code x-signature} de una notificacion de Mercado Pago (spec §6.2 paso 1). Lo
 * implementa {@code organization.infrastructure.mercadopago.FirmaDeNotificacion}.
 */
public interface VerificadorDeNotificacion {

	/** Si hay secreto de webhook configurado; sin el, una firma no se puede verificar. */
	boolean configurado();

	/**
	 * @param xSignature cabecera {@code x-signature} ({@code ts=…,v1=…})
	 * @param xRequestId cabecera {@code x-request-id}; puede faltar
	 * @param dataId     {@code data.id} de la notificacion
	 * @param ahora      para rechazar un {@code ts} a mas de 5 minutos
	 */
	boolean valida(String xSignature, String xRequestId, String dataId, Instant ahora);
}
