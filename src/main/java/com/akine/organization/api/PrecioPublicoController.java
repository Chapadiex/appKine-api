package com.akine.organization.api;

import com.akine.organization.api.dto.PreciosVigentesResponse;
import com.akine.organization.application.PrecioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;

/** Precios de la suscripcion para la landing (27/11/2026), sin sesion. */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class PrecioPublicoController {

	private final PrecioService precios;

	public PrecioPublicoController(PrecioService precios) {
		this.precios = precios;
	}

	@GetMapping(path = "/api/v1/public/precios", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getPreciosPublicos",
			summary = "Precios, descuentos y tipo de cambio vigentes de la suscripcion",
			description = """
					Publico, sin sesion y cacheable un minuto. Precios mensuales finales en dolares (IVA \
					incluido), uno por plan y combinacion de servicios mas la IA, escalones de descuento por \
					cantidad de meses y el tipo de cambio vigente con que se paga en pesos (nulo si no hay). \
					Con listas vacias, todavia no se cargaron: el armador de la landing se ve sin precios.""")
	@ApiResponse(responseCode = "200", description = "Precios y escalones vigentes",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = PreciosVigentesResponse.class)))
	public ResponseEntity<PreciosVigentesResponse> vigentes() {
		return ResponseEntity.ok()
				.cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
				.body(PreciosVigentesResponse.from(precios.vigentes(Instant.now())));
	}
}
