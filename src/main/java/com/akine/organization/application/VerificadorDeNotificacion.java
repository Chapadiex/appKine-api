package com.akine.organization.application;

import java.time.Instant;

/**
 * Valida la firma {@code x-signature} de una notificacion de Mercado Pago (spec §6.2 paso 1). Lo
 * implementa {@code organization.infrastructure.mercadopago.FirmaDeNotificacion}.
 */
public interface VerificadorDeNotificacion {

	/** Lo que dice la firma de una notificacion. */
	enum Resultado {
		/** HMAC correcto y {@code ts} reciente. */
		VALIDA,
		/**
		 * HMAC correcto con un {@code ts} viejo: Mercado Pago reintenta con el {@code ts} original
		 * (spec §15.2), asi que se trata como una notificacion sin firma y se procesa igual.
		 */
		VENCIDA,
		/** Firma mal formada o HMAC que no coincide: 401. */
		INVALIDA
	}

	/** Si hay secreto de webhook configurado; sin el, una firma no se puede verificar. */
	boolean configurado();

	/**
	 * @param xSignature cabecera {@code x-signature} ({@code ts=…,v1=…})
	 * @param xRequestId cabecera {@code x-request-id}; puede faltar
	 * @param dataId     {@code data.id} de la notificacion
	 * @param ahora      para marcar {@link Resultado#VENCIDA} un {@code ts} a mas de 5 minutos
	 */
	Resultado verificar(String xSignature, String xRequestId, String dataId, Instant ahora);
}
