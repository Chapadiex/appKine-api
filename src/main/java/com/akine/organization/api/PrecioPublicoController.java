package com.akine.organization.api;

import com.akine.organization.api.dto.PreciosVigentesResponse;
import com.akine.organization.application.PasarelaDePago;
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
	private final PasarelaDePago pasarela;

	public PrecioPublicoController(PrecioService precios, PasarelaDePago pasarela) {
		this.precios = precios;
		this.pasarela = pasarela;
	}

	@GetMapping(path = "/api/v1/public/precios", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getPreciosPublicos",
			summary = "Precios, descuentos y tipo de cambio vigentes de la suscripcion",
			description = """
					Publico, sin sesion y cacheable un minuto. Precios mensuales finales en dolares (IVA \
					incluido), uno por plan y combinacion de servicios mas la IA, escalones de descuento por \
					cantidad de meses y el tipo de cambio vigente con que se paga en pesos (nulo si no hay). \
					Con listas vacias, todavia no se cargaron: el armador de la landing se ve sin precios. \
					pagoEnLinea dice si se puede comprar en linea; con false la landing oculta Comprar ahora.""")
	@ApiResponse(responseCode = "200", description = "Precios y escalones vigentes",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = PreciosVigentesResponse.class)))
	public ResponseEntity<PreciosVigentesResponse> vigentes() {
		PrecioService.PreciosVigentes vigentes = precios.vigentes(Instant.now());
		// El mismo criterio con que la compra responde 404 (apagado) o 409 (falta un precio o el tipo
		// de cambio): si no se puede comprar, la landing no ofrece el boton.
		boolean pagoEnLinea = pasarela.habilitada() && vigentes.tipoDeCambio() != null
				&& precios.completos(vigentes.precios());
		return ResponseEntity.ok()
				.cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
				.body(PreciosVigentesResponse.from(vigentes, pagoEnLinea));
	}
}
