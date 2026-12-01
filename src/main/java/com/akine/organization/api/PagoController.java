package com.akine.organization.api;

import com.akine.organization.api.dto.CrearPagoRequest;
import com.akine.organization.api.dto.IntentoDePagoResponse;
import com.akine.organization.api.dto.PagoIniciadoResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PagoService;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Pagar la suscripcion con Mercado Pago (27/11/2026, docs/diseno/AKINE-pago-mercadopago.md §6 y §7).
 *
 * <p>Las rutas cuelgan de {@code /subscription} a proposito: es el unico prefijo que el filtro de
 * tenant deja escribir con el centro en solo lectura, y estas tres (mas la cotizacion) las unicas
 * que deja pasar con el centro sin acceso por falta de pago. Todas exigen {@code tenant:update}.
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class PagoController {

	private static final String BASE = "/api/v1/organizations/{orgId}/subscription/pagos";

	private final PagoService pagos;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PagoController(PagoService pagos, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.pagos = pagos;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@PostMapping(path = BASE, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "crearPagoDeSuscripcion",
			summary = "Pagar la suscripcion con Mercado Pago",
			description = """
					Cotiza lo contratado por los meses pedidos, crea el intento con ese total congelado y \
					la preferencia de Checkout Pro, y devuelve la URL a la que redirigir. El cliente no \
					manda montos. Idempotente por Idempotency-Key: la misma clave devuelve el mismo \
					intento. Funciona con el centro en solo lectura o sin acceso por falta de pago. \
					Requiere tenant:update. Con el pago en linea apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Intento creado; redirigir a initPoint",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PagoIniciadoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Meses fuera de 1 a 12 o falta Idempotency-Key",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Pago en linea apagado, o centro de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Suscripcion suspendida o cancelada por la plataforma "
					+ "(pago-no-admitido), falta un precio (precio-no-definido) o la clave se uso con otros meses "
					+ "(idempotency-key-conflict)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "502", description = "Mercado Pago no respondio (pago-no-disponible)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PagoIniciadoResponse> crear(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Clave de idempotencia del intento, hasta 100 caracteres")
			@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CrearPagoRequest request) {
		ApiActor actor = exigirEditor(orgId);
		PagoService.PagoIniciado pago = pagos.crear(orgId, request.meses(), actor.accountId(), idempotencyKey);
		return ResponseEntity.status(HttpStatus.CREATED).body(PagoIniciadoResponse.from(pago));
	}

	@GetMapping(path = BASE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "listarPagosDeSuscripcion",
			summary = "Pagos con Mercado Pago del centro",
			description = "Los ultimos 50 intentos de pago, el mas nuevo primero. Requiere tenant:update. "
					+ "Con el pago en linea apagado responde 404.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Intentos, el mas nuevo primero",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = IntentoDePagoResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Pago en linea apagado, o centro de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<IntentoDePagoResponse>> listar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		exigirEditor(orgId);
		return ResponseEntity.ok(pagos.listar(orgId).stream().map(IntentoDePagoResponse::from).toList());
	}

	@GetMapping(path = BASE + "/{intentoId}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "verPagoDeSuscripcion",
			summary = "Estado de un pago con Mercado Pago",
			description = """
					El estado real del intento, que es lo que muestra la pantalla al volver de Mercado \
					Pago (no el status de la URL, que se puede editar). Requiere tenant:update. Con el \
					pago en linea apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Intento de pago",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = IntentoDePagoResponse.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, es de otro centro, o el pago en linea "
					+ "esta apagado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IntentoDePagoResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador publico del intento") @PathVariable UUID intentoId) {
		exigirEditor(orgId);
		return ResponseEntity.ok(IntentoDePagoResponse.from(pagos.ver(orgId, intentoId)));
	}

	private ApiActor exigirEditor(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor;
	}
}
