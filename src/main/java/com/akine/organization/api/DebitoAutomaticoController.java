package com.akine.organization.api;

import com.akine.organization.api.dto.ActivarDebitoRequest;
import com.akine.organization.api.dto.DebitoAutomaticoResponse;
import com.akine.organization.api.dto.DebitoIniciadoResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.DebitoAutomaticoService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Debito automatico de la suscripcion con Mercado Pago (01/12/2026,
 * docs/diseno/AKINE-debito-automatico.md §7). Las rutas del centro cuelgan de {@code /subscription}
 * como las del pago por periodo: es el prefijo que el filtro de tenant deja escribir con el centro en
 * solo lectura o sin acceso por falta de pago. Exigen {@code tenant:update}.
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class DebitoAutomaticoController {

	private static final String BASE = "/api/v1/organizations/{orgId}/subscription/debito-automatico";

	private final DebitoAutomaticoService debitos;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public DebitoAutomaticoController(DebitoAutomaticoService debitos, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.debitos = debitos;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = BASE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "verDebitoAutomatico", summary = "Debito automatico del centro",
			description = """
					El debito vivo (pendiente, autorizado o pausado). Si sigue pendiente consulta a Mercado \
					Pago, asi la pantalla ve la autorizacion aunque la notificacion no haya llegado. \
					Requiere tenant:update. Sin debito, o con el pago en linea apagado, responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Debito vivo",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DebitoAutomaticoResponse.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Sin debito vivo, pago en linea apagado o centro de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<DebitoAutomaticoResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		exigirEditor(orgId);
		return ResponseEntity.ok(DebitoAutomaticoResponse.from(debitos.ver(orgId)));
	}

	@PostMapping(path = BASE, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "activarDebitoAutomatico", summary = "Activar el debito automatico",
			description = """
					Cotiza un mes de lo contratado, crea la suscripcion de Mercado Pago y devuelve la URL \
					donde el centro la autoriza. El primer cobro cae al vencer lo ya pagado (o la prueba); \
					si ya vencio, en el momento. El monto se actualiza solo con el tipo de cambio y los \
					precios. Idempotente por Idempotency-Key. Requiere tenant:update. Con el debito \
					automatico apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Debito creado; redirigir a initPoint",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DebitoIniciadoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Correo invalido o falta Idempotency-Key",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Debito automatico apagado, o centro de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Ya hay un debito vivo (debito-automatico-ya-activo), "
					+ "un pago por periodo sin terminar (pago-en-curso), suscripcion frenada por la plataforma "
					+ "(pago-no-admitido) o falta un precio (precio-no-definido)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "502", description = "Mercado Pago no respondio (pago-no-disponible)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<DebitoIniciadoResponse> activar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Clave de idempotencia, hasta 100 caracteres")
			@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody ActivarDebitoRequest request) {
		ApiActor actor = exigirEditor(orgId);
		return ResponseEntity.status(HttpStatus.CREATED).body(DebitoIniciadoResponse.from(
				debitos.activar(orgId, request.emailPagador(), actor.accountId(), idempotencyKey)));
	}

	@DeleteMapping(path = BASE, produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(operationId = "cancelarDebitoAutomatico", summary = "Cancelar el debito automatico",
			description = """
					Cancela la suscripcion en Mercado Pago y el debito. Lo ya pagado se mantiene. Si Mercado \
					Pago no responde, 502 y no cambia nada. Requiere tenant:update.""")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Cancelado"),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Sin debito vivo, pago en linea apagado o centro de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "502", description = "Mercado Pago no respondio (pago-no-disponible)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> cancelar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = exigirEditor(orgId);
		debitos.cancelarPorCentro(orgId, actor.accountId());
		return ResponseEntity.noContent().build();
	}

	@GetMapping(path = "/api/v1/platform/organizations/{orgId}/debito-automatico",
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "verDebitoAutomaticoDePlataforma",
			summary = "Debito automatico de un centro (plataforma)",
			description = "El debito vivo del centro, como lo ve el centro. Sin debito, 404. Requiere rol de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Debito vivo",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DebitoAutomaticoResponse.class))),
			@ApiResponse(responseCode = "403", description = "Sin rol de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Sin debito vivo o pago en linea apagado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<DebitoAutomaticoResponse> verDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		authorizationGuard.requirePlatformAdmin(ApiActor.current(tenantContextHolder).platformAdmin());
		return ResponseEntity.ok(DebitoAutomaticoResponse.from(debitos.ver(orgId)));
	}

	@PostMapping(path = "/api/v1/platform/organizations/{orgId}/debito-automatico/cancelacion",
			produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(operationId = "cancelarDebitoAutomaticoDePlataforma",
			summary = "Cancelar el debito automatico de un centro (plataforma)",
			description = "Igual que la cancelacion del centro, desde la consola. Requiere rol de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Cancelado"),
			@ApiResponse(responseCode = "403", description = "Sin rol de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Sin debito vivo o pago en linea apagado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "502", description = "Mercado Pago no respondio (pago-no-disponible)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> cancelarDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		debitos.cancelarPorPlataforma(orgId, actor.accountId());
		return ResponseEntity.noContent().build();
	}

	private ApiActor exigirEditor(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor;
	}
}
