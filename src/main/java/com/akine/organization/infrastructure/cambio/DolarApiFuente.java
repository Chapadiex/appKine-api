package com.akine.organization.infrastructure.cambio;

import com.akine.organization.application.FuenteDeTipoDeCambio;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * Dolar oficial del Banco Nacion, precio de venta, desde dolarapi.com (06/12/2026).
 *
 * <p>{@code GET /v1/dolares/{casa}} responde
 * {@code {"casa":"oficial","compra":1595,"venta":1645,"fechaActualizacion":"2026-12-04T18:00:00.000Z"}}.
 * Se usa {@code venta}: es lo que pagaria el centro por comprar dolares.
 */
final class DolarApiFuente implements FuenteDeTipoDeCambio {

	private static final Logger log = LoggerFactory.getLogger(DolarApiFuente.class);

	private final RestClient restClient;
	private final String casa;

	DolarApiFuente(RestClient.Builder builder, TipoDeCambioProperties properties) {
		this.restClient = builder
				.baseUrl(properties.baseUrl())
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.defaultHeader(HttpHeaders.USER_AGENT, "AKINE")
				.build();
		this.casa = properties.casa();
	}

	@Override
	public CotizacionPublicada consultar() {
		JsonNode cuerpo;
		try {
			cuerpo = restClient.get().uri("/v1/dolares/{casa}", casa).retrieve().body(JsonNode.class);
		} catch (RestClientException falla) {
			log.warn("dolarapi.com no respondio: {}", falla.getMessage());
			throw new TipoDeCambioNoDisponibleException("dolarapi.com no respondio", falla);
		}
		JsonNode venta = cuerpo == null ? null : cuerpo.get("venta");
		if (venta == null || !venta.isNumber()) {
			throw new TipoDeCambioNoDisponibleException("dolarapi.com devolvio un cuerpo sin precio de venta");
		}
		return new CotizacionPublicada(venta.decimalValue(), fecha(cuerpo.get("fechaActualizacion")),
				"Banco Nación, dólar " + casa + " (venta), vía dolarapi.com");
	}

	private static Instant fecha(JsonNode nodo) {
		if (nodo == null || !nodo.isString()) {
			return null;
		}
		try {
			return Instant.parse(nodo.asString());
		} catch (DateTimeParseException e) {
			return null;
		}
	}
}
