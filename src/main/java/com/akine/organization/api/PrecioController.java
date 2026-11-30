package com.akine.organization.api;

import com.akine.organization.api.dto.CargarPreciosRequest;
import com.akine.organization.api.dto.CotizacionResponse;
import com.akine.organization.api.dto.PreciosVigentesResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PrecioService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Precios de la suscripcion que carga la plataforma y cotizacion del centro (27/11/2026,
 * docs/diseno/AKINE-pago-mercadopago.md §4 y §10). Como el resto de {@code /platform/**}, responde
 * 403 y no 404 a quien no es de plataforma.
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class PrecioController {

	private final PrecioService precios;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PrecioController(PrecioService precios, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.precios = precios;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = "/api/v1/platform/precios", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getPreciosDePlataforma",
			summary = "Precios y descuentos vigentes, para la plataforma",
			description = "Lo mismo que el listado publico: precios en dolares, escalones y tipo de cambio "
					+ "vigente. Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Precios y escalones vigentes",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PreciosVigentesResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PreciosVigentesResponse> vigentes() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(PreciosVigentesResponse.from(precios.vigentes(Instant.now())));
	}

	@PostMapping(path = "/api/v1/platform/precios", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "cargarPrecios",
			summary = "Cargar una tanda de precios y descuentos",
			description = """
					Inserta una tanda completa con un mismo vigenteDesde, ahora si no se manda: un precio \
					en dolares por cada plan ofrecido y cada combinacion de servicios (ACTIVIDADES, \
					KINESIOLOGIA, AMBOS), el de la IA y todos los escalones. Nunca edita ni borra lo \
					anterior: lo vigente es la tanda de mayor vigenteDesde que ya llego. Los precios son \
					finales, IVA incluido; el tipo de cambio se carga aparte. Sin \
					escalones, queda un escalon de 2 meses al 0 %. Queda auditado. Reservado a la \
					administracion de plataforma.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Tanda cargada; trae lo vigente desde su fecha",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PreciosVigentesResponse.class))),
			@ApiResponse(responseCode = "400", description = "Un precio o un escalon invalido o repetido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PreciosVigentesResponse> cargar(@Valid @RequestBody CargarPreciosRequest request) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		PrecioService.PreciosVigentes cargados = precios.cargar(request.aCarga(), actor.accountId());
		return ResponseEntity.status(HttpStatus.CREATED).body(PreciosVigentesResponse.from(cargados));
	}

	@GetMapping(path = "/api/v1/platform/precios/historial", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getHistorialDePrecios",
			summary = "Historial de tandas de precios",
			description = "Todas las tandas cargadas, la de vigenteDesde mas nuevo primero. Reservado a la "
					+ "administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Tandas, la mas nueva primero. Vacio si no hay",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = PreciosVigentesResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<PreciosVigentesResponse>> historial() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(precios.historial().stream().map(PreciosVigentesResponse::from).toList());
	}

	@GetMapping(path = "/api/v1/organizations/{orgId}/subscription/cotizacion",
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "cotizarSuscripcion",
			summary = "Cotizar la contratacion del centro por una cantidad de meses",
			description = """
					Calcula lo que cuesta lo que el centro tiene contratado (plan con sus servicios e IA) \
					por 1 a 12 meses, con el descuento del mayor escalon que alcanza. Montos en dolares, \
					IVA incluido, y el total en pesos al tipo de cambio vigente, que es lo que se paga. Si \
					falta el precio de algo contratado o el tipo de cambio, responde 409 precio-no-definido. \
					Requiere tenant:update (el ORG_ADMIN del centro). Funciona aunque el pago en linea \
					este apagado.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Cotizacion",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = CotizacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Meses fuera de 1 a 12",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo activo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Falta el precio de algo contratado o el tipo de cambio (precio-no-definido)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<CotizacionResponse> cotizar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Meses a cotizar, de 1 a 12", example = "6") @RequestParam int meses) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(CotizacionResponse.from(meses, precios.cotizarContratacion(orgId, meses)));
	}
}
