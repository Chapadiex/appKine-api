package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Mercado Pago Checkout Pro por su API REST, con {@link RestClient} y sin el SDK oficial (spec §9).
 *
 * <ul>
 *   <li>{@code POST /checkout/preferences}: un item con el total congelado del intento, el
 *       {@code external_reference} = referencia del intento, la URL de notificacion y las de retorno
 *       a Suscripcion con {@code ?pago=<referencia>}.</li>
 *   <li>{@code GET /v1/payments/{id}} y {@code GET /v1/payments/search?external_reference=}: lo que
 *       se usa para decidir; nunca el cuerpo de una notificacion.</li>
 * </ul>
 *
 * <p>Autenticacion {@code Bearer} con el access token, que no se loguea nunca. Los cuerpos de
 * respuesta tampoco: pueden traer datos del pagador. Cualquier falla de red, un 4xx/5xx o un
 * cuerpo que no se entiende es {@link PagoNoDisponibleException}.
 */
public final class MercadoPagoPasarela implements PasarelaDePago {

	private static final Logger log = LoggerFactory.getLogger(MercadoPagoPasarela.class);

	/** Formato de fechas que pide Mercado Pago: ISO 8601 con milisegundos y offset. */
	private static final DateTimeFormatter FECHA =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx").withZone(ZoneOffset.UTC);

	private static final String RUTA_DE_RETORNO = "/organizacion/suscripcion?pago=";

	private final RestClient restClient;
	private final MercadoPagoProperties properties;

	/**
	 * @param builder con el {@code requestFactory} (y sus timeouts) ya puesto por quien lo cablea,
	 *                igual que {@code NominatimGeocodificador}
	 */
	public MercadoPagoPasarela(RestClient.Builder builder, MercadoPagoProperties properties) {
		this.properties = properties;
		this.restClient = builder
				.baseUrl(properties.baseUrl())
				.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.accessToken())
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	@Override
	public PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud) {
		String retorno = urlPublica(solicitud.rutaDeRetorno() != null
				? solicitud.rutaDeRetorno() : RUTA_DE_RETORNO + solicitud.referencia());
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("title", solicitud.titulo());
		item.put("quantity", 1);
		item.put("currency_id", solicitud.moneda());
		item.put("unit_price", solicitud.total());

		Map<String, Object> cuerpo = new LinkedHashMap<>();
		cuerpo.put("items", List.of(item));
		cuerpo.put("external_reference", solicitud.referencia().toString());
		cuerpo.put("notification_url", properties.notificationUrl());
		cuerpo.put("back_urls", Map.of("success", retorno, "pending", retorno, "failure", retorno));
		// Mercado Pago rechaza auto_return (400 invalid_auto_return) si el retorno no es https, como
		// http://localhost en desarrollo: ahí se vuelve con "Volver al sitio" y la pantalla consulta igual.
		if (retorno.startsWith("https://")) {
			cuerpo.put("auto_return", "approved");
		}
		// Una sola cuota: las cuotas sin interes las paga el vendedor y se comerian el descuento por meses.
		cuerpo.put("payment_methods", Map.of("installments", 1));
		cuerpo.put("expires", true);
		cuerpo.put("expiration_date_to", FECHA.format(solicitud.expiraEn()));
		if (solicitud.emailDelPagador() != null) {
			cuerpo.put("payer", Map.of("email", solicitud.emailDelPagador()));
		}

		JsonNode respuesta = llamar("crear la preferencia", false, () -> restClient.post()
				.uri("/checkout/preferences")
				.contentType(MediaType.APPLICATION_JSON)
				.body(cuerpo)
				.retrieve()
				.body(JsonNode.class));
		String id = texto(respuesta, "id");
		String initPoint = texto(respuesta, "init_point");
		if (id == null || initPoint == null) {
			throw new PagoNoDisponibleException("Mercado Pago devolvio una preferencia sin id o sin init_point");
		}
		log.info("Preferencia de Mercado Pago creada: intento={} preferencia={}", solicitud.referencia(), id);
		return new PreferenciaCreada(id, initPoint);
	}

	@Override
	public String urlPublica(String ruta) {
		return properties.publicWebUrl() + ruta;
	}

	@Override
	public Optional<PagoInformado> consultarPago(String pagoId) {
		JsonNode pago = llamar("consultar el pago", true, () -> restClient.get()
				.uri("/v1/payments/{id}", pagoId)
				.retrieve()
				.body(JsonNode.class));
		return pago == null ? Optional.empty() : Optional.of(pagoInformado(pago));
	}

	@Override
	public Optional<PagoInformado> buscarPorReferencia(UUID referencia) {
		JsonNode busqueda = llamar("buscar el pago", false, () -> restClient.get()
				.uri(uri -> uri.path("/v1/payments/search")
						.queryParam("external_reference", referencia.toString())
						.queryParam("sort", "date_created")
						.queryParam("criteria", "desc")
						.build())
				.retrieve()
				.body(JsonNode.class));
		JsonNode resultados = busqueda == null ? null : busqueda.path("results");
		if (resultados == null || !resultados.isArray() || resultados.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(pagoInformado(resultados.get(0)));
	}

	/**
	 * Hace la llamada y traduce toda falla a {@link PagoNoDisponibleException} <b>sin causa</b>: el
	 * mensaje de una {@link RestClientResponseException} incluye el cuerpo de la respuesta, que puede
	 * traer datos del pagador, y una causa encadenada termina en cualquier log con traza.
	 *
	 * @param noEncontradoEsVacio un 404 devuelve {@code null} en vez de fallar
	 */
	private static JsonNode llamar(String que, boolean noEncontradoEsVacio, Supplier<JsonNode> llamada) {
		try {
			JsonNode respuesta = llamada.get();
			if (respuesta == null || !respuesta.isObject()) {
				throw new PagoNoDisponibleException("Mercado Pago devolvio un cuerpo que no se entiende al " + que);
			}
			return respuesta;
		} catch (RestClientResponseException falla) {
			if (noEncontradoEsVacio && falla.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
				return null;
			}
			// Solo el codigo: el cuerpo puede traer datos del pagador.
			log.warn("Mercado Pago respondio {} al {}", falla.getStatusCode().value(), que);
			throw new PagoNoDisponibleException(
					"Mercado Pago respondio " + falla.getStatusCode().value() + " al " + que);
		} catch (RestClientException falla) {
			log.warn("Mercado Pago no respondio al {}: {}", que, falla.getClass().getSimpleName());
			throw new PagoNoDisponibleException("Mercado Pago no respondio al " + que);
		}
	}

	private static PagoInformado pagoInformado(JsonNode pago) {
		String pagoId = texto(pago, "id");
		if (pagoId == null) {
			throw new PagoNoDisponibleException("Mercado Pago devolvio un pago sin id");
		}
		JsonNode monto = pago.path("transaction_amount");
		String referencia = texto(pago, "external_reference");
		return new PagoInformado(
				pagoId,
				texto(pago, "status"),
				texto(pago, "status_detail"),
				monto.isNumber() ? monto.decimalValue() : null,
				texto(pago, "currency_id"),
				uuid(referencia));
	}

	private static UUID uuid(String texto) {
		if (texto == null) {
			return null;
		}
		try {
			return UUID.fromString(texto);
		} catch (IllegalArgumentException noEsNuestra) {
			return null;
		}
	}

	private static String texto(JsonNode nodo, String clave) {
		JsonNode valor = nodo.path(clave);
		if (valor.isMissingNode() || valor.isNull()) {
			return null;
		}
		String texto = valor.asString();
		return texto == null || texto.isBlank() ? null : texto;
	}
}
