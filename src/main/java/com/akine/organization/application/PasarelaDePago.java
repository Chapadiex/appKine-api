package com.akine.organization.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto hacia la pasarela de pago (Mercado Pago Checkout Pro, spec §6 y §9). Lo implementa
 * {@code organization.infrastructure.mercadopago}: el adaptador real o el apagado.
 *
 * <p>Las fallas de comunicacion se informan con
 * {@link com.akine.organization.domain.exception.PagoNoDisponibleException}.
 */
public interface PasarelaDePago {

	/**
	 * Si el pago en linea esta prendido en este despliegue ({@code akine.pago.mercadopago.enabled}).
	 * Apagado, las operaciones de pago responden 404.
	 */
	default boolean habilitada() {
		return true;
	}

	/**
	 * La URL absoluta del frontend para {@code ruta} (que empieza con {@code /}). La compra directa la
	 * usa para responder al campo trampa con la propia pagina de resultado (tramo B §9.9).
	 */
	default String urlPublica(String ruta) {
		return ruta;
	}

	/** Crea la preferencia de Checkout Pro. La URL de notificacion y las de retorno las pone el adaptador. */
	PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud);

	/** Consulta un pago por su id de Mercado Pago; vacio si no existe. */
	Optional<PagoInformado> consultarPago(String pagoId);

	/** El pago mas reciente con ese {@code external_reference}; vacio si todavia no hay. */
	Optional<PagoInformado> buscarPorReferencia(UUID referencia);

	/**
	 * Lo que se le pide a la pasarela para cobrar un intento.
	 *
	 * @param referencia      id publico del intento: va en {@code external_reference} y en las URL de retorno
	 * @param titulo          titulo del unico item ("AKINE — plan — n mes(es)")
	 * @param total           total congelado del intento, en {@code moneda}
	 * @param moneda          ISO 4217, hoy siempre ARS
	 * @param expiraEn        la preferencia no se puede pagar despues de esto
	 * @param emailDelPagador email del administrador que paga (o del comprador); puede ser nulo
	 * @param rutaDeRetorno   ruta del frontend, con su query, a la que vuelve el usuario; nula = la de
	 *                        Suscripcion con {@code ?pago=<referencia>}
	 */
	record SolicitudDePreferencia(UUID referencia, String titulo, BigDecimal total, String moneda,
			Instant expiraEn, String emailDelPagador, String rutaDeRetorno) {

		/** Un pago del centro: vuelve a Suscripcion. */
		public SolicitudDePreferencia(UUID referencia, String titulo, BigDecimal total, String moneda,
				Instant expiraEn, String emailDelPagador) {
			this(referencia, titulo, total, moneda, expiraEn, emailDelPagador, null);
		}
	}

	/** Preferencia creada: su id y la URL a la que se redirige al centro. */
	record PreferenciaCreada(String preferenciaId, String initPoint) {
	}

	/** Lo que Mercado Pago informa de un pago, leido de su API (nunca del cuerpo de una notificacion). */
	record PagoInformado(String pagoId, String status, String statusDetail, BigDecimal monto, String moneda,
			UUID referenciaExterna) {
	}
}
