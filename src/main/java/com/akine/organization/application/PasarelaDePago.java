package com.akine.organization.application;

import com.akine.organization.domain.exception.PagoNoDisponibleException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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

	/** Igual, en el subdominio del centro si hay subdominios por centro ({@code null} = la raiz). */
	default String urlPublica(String ruta, Long organizationId) {
		return urlPublica(ruta);
	}

	/** Crea la preferencia de Checkout Pro. La URL de notificacion y las de retorno las pone el adaptador. */
	PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud);

	/** Consulta un pago por su id de Mercado Pago; vacio si no existe. */
	Optional<PagoInformado> consultarPago(String pagoId);

	/** El pago mas reciente con ese {@code external_reference}; vacio si todavia no hay. */
	Optional<PagoInformado> buscarPorReferencia(UUID referencia);

	// ---- Debito automatico (V68, docs/diseno/AKINE-debito-automatico.md) -----------------------
	// Por defecto fallan como la pasarela apagada: solo el adaptador real los implementa.

	/** Crea la suscripcion de Mercado Pago ({@code POST /preapproval}) en estado pendiente. */
	default SuscripcionCreada crearSuscripcion(SolicitudDeSuscripcion solicitud) {
		throw new PagoNoDisponibleException(
				"El pago en linea esta apagado en este despliegue");
	}

	/** Consulta la suscripcion por su id de Mercado Pago; vacio si no existe. */
	default Optional<SuscripcionInformada> consultarSuscripcion(String preapprovalId) {
		return Optional.empty();
	}

	/** Cambia el monto mensual que cobra la suscripcion desde el proximo cobro. */
	default void cambiarMonto(String preapprovalId, BigDecimal montoArs) {
		throw new PagoNoDisponibleException(
				"El pago en linea esta apagado en este despliegue");
	}

	/** Cancela la suscripcion; Mercado Pago deja de cobrar. */
	default void cancelarSuscripcion(String preapprovalId) {
		throw new PagoNoDisponibleException(
				"El pago en linea esta apagado en este despliegue");
	}

	/** Consulta un cobro autorizado de una suscripcion ({@code GET /authorized_payments/{id}}). */
	default Optional<CobroAutorizado> consultarCobroAutorizado(String id) {
		return Optional.empty();
	}

	/**
	 * Los cobros autorizados mas recientes de una suscripcion
	 * ({@code GET /authorized_payments/search?preapproval_id=}), del mas nuevo al mas viejo. Es la
	 * conciliacion: un aviso de cobro que se perdio se recupera desde aca.
	 */
	default List<CobroAutorizado> buscarCobrosAutorizados(String preapprovalId) {
		return List.of();
	}

	/**
	 * Lo que se le pide a la pasarela para crear la suscripcion de un centro.
	 *
	 * @param referencia   id publico del debito: va en {@code external_reference} y en el retorno
	 * @param titulo       "AKINE — plan — mensual"
	 * @param montoArs     monto mensual en pesos
	 * @param emailPagador el de la cuenta de Mercado Pago del que paga
	 * @param inicio       primer cobro; nulo o pasado = ahora
	 */
	record SolicitudDeSuscripcion(UUID referencia, String titulo, BigDecimal montoArs, String emailPagador,
			Instant inicio, Long organizationId) {

		/** Sin centro: la URL de retorno va a la raiz. */
		public SolicitudDeSuscripcion(UUID referencia, String titulo, BigDecimal montoArs, String emailPagador,
				Instant inicio) {
			this(referencia, titulo, montoArs, emailPagador, inicio, null);
		}
	}

	record SuscripcionCreada(String preapprovalId, String initPoint) {
	}

	/** Lo que Mercado Pago informa de una suscripcion, leido de su API. */
	record SuscripcionInformada(String preapprovalId, String status, UUID referenciaExterna, BigDecimal montoArs,
			Instant proximoCobro) {
	}

	/** Un cobro autorizado de una suscripcion: el monto y el pago que lo cobro, si ya hay. */
	record CobroAutorizado(String id, String preapprovalId, BigDecimal monto, String moneda, String pagoId,
			String estadoPago) {
	}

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
	 * @param organizationId  el centro que paga: con subdominios por centro la vuelta es a su subdominio
	 *                        (09/12/2026). Nulo = la raiz (compra directa desde la landing)
	 */
	record SolicitudDePreferencia(UUID referencia, String titulo, BigDecimal total, String moneda,
			Instant expiraEn, String emailDelPagador, String rutaDeRetorno, Long organizationId) {

		public SolicitudDePreferencia(UUID referencia, String titulo, BigDecimal total, String moneda,
				Instant expiraEn, String emailDelPagador, String rutaDeRetorno) {
			this(referencia, titulo, total, moneda, expiraEn, emailDelPagador, rutaDeRetorno, null);
		}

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
