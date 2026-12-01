package com.akine.organization.api;

import com.akine.organization.api.dto.ContratacionResponse;
import com.akine.organization.api.dto.UpdateContratacionRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ContratacionService;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Contratacion de un centro (18/11/2026, docs/diseno/AKINE-landing-y-ofertas.md): el centro la
 * lee para saber que mostrar; la plataforma la lee y la cambia.
 */
@RestController
@Tag(name = "Contratacion", description = "Plan, servicios, adicionales y prueba gratis de un centro")
public class ContratacionController {

	private final ContratacionService contratacionService;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;
	private final com.akine.organization.application.AjustesDeContratacionService ajustes;

	public ContratacionController(
			ContratacionService contratacionService,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder,
			com.akine.organization.application.AjustesDeContratacionService ajustes) {
		this.ajustes = ajustes;
		this.contratacionService = contratacionService;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = "/api/v1/organizations/{orgId}/contratacion", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getContratacionDeOrganizacion",
			summary = "Lo que el centro tiene contratado",
			description = "Plan, servicios, adicionales y estado de la prueba gratis. Requiere ser miembro "
					+ "vigente. La pantalla lo usa para mostrar solo lo contratado; quien decide es el "
					+ "servidor, que responde 409 feature-not-available a una operacion de un servicio no "
					+ "contratado.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Contratacion del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ContratacionResponse.class))),
			@ApiResponse(responseCode = "403", description = "No hay sesion autenticada o falta el contexto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ContratacionResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireMember(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(ContratacionResponse.from(contratacionService.ver(orgId)));
	}

	@GetMapping(path = "/api/v1/platform/organizations/{orgId}/contratacion",
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getContratacionDeCentroEnPlataforma",
			summary = "Contratacion de un centro, para la plataforma",
			description = "La misma lectura que ve el centro, reservada a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Contratacion del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ContratacionResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ContratacionResponse> verEnPlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(ContratacionResponse.from(contratacionService.ver(orgId)));
	}

	@PutMapping(path = "/api/v1/platform/organizations/{orgId}/contratacion",
			consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "updateContratacionDeCentro",
			summary = "Cambiar la contratacion de un centro",
			description = """
					Reemplazo completo: plan ofrecido, servicios (al menos uno) y adicionales. Con \
					contratar=true una suscripcion en PRUEBA pasa a ACTIVA. Bajar de plan no toca lo que \
					ya existe: solo rechaza las altas que excedan el tope nuevo. Reservado a la \
					administracion de plataforma. Version vieja: 409 concurrent-modification. Con 					rigeDesde futuro el cambio queda programado (la respuesta es la contratacion de hoy) y 					reemplaza al que hubiera; con costo mayor que cero queda un cargo pendiente.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Contratacion actualizada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ContratacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Sin servicios, o un campo fuera de vocabulario",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro o el plan no existen, o el plan no se ofrece",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version quedo vieja, o la suscripcion esta "
					+ "suspendida o cancelada",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ContratacionResponse> cambiar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody UpdateContratacionRequest request) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(ContratacionResponse.from(ajustes.cambiar(
				orgId, request.planCode(), servicios(request.servicios()), adicionales(request.adicionales()),
				request.contratar(), request.version(), request.rigeDesde(), request.costo(), actor.accountId())));
	}

	@GetMapping(path = "/api/v1/platform/organizations/{orgId}/contratacion/ajustes",
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getAjustesDeContratacion",
			summary = "Cambio programado y cargos de ajuste de un centro",
			description = "El cambio de contratacion que rige desde una fecha futura, si hay, y los cargos de "
					+ "ajuste (pendientes, pagados y anulados). Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Ajustes del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = com.akine.organization.api.dto.AjustesDeContratacionResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<com.akine.organization.api.dto.AjustesDeContratacionResponse> verAjustes(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(com.akine.organization.api.dto.AjustesDeContratacionResponse.from(
				ajustes.ver(orgId), ajustes::nombreDePlan));
	}

	@org.springframework.web.bind.annotation.DeleteMapping(
			path = "/api/v1/platform/organizations/{orgId}/contratacion/cambio-programado",
			produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(
			operationId = "cancelarCambioProgramado",
			summary = "Cancelar el cambio de contratacion programado",
			description = "Lo deja CANCELADO: la contratacion sigue como esta. Reservado a la administracion "
					+ "de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Cancelado"),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe o no tiene cambio programado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> cancelarProgramado(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		ajustes.cancelarProgramado(orgId);
		return ResponseEntity.noContent().build();
	}

	@org.springframework.web.bind.annotation.PostMapping(
			path = "/api/v1/platform/organizations/{orgId}/cargos/{cargoId}/resolucion",
			consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(
			operationId = "resolverCargoDeSuscripcion",
			summary = "Registrar pagado o anular un cargo de ajuste",
			description = "Solo un cargo PENDIENTE. Pagado no extiende el periodo: eso lo hace un cobro. "
					+ "Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Resuelto"),
			@ApiResponse(responseCode = "400", description = "Nota de mas de 200 caracteres",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El cargo no existe, es de otro centro o ya no esta "
					+ "pendiente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> resolverCargo(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador del cargo", example = "1") @PathVariable long cargoId,
			@Valid @RequestBody com.akine.organization.api.dto.ResolverCargoRequest request) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		ajustes.resolverCargo(orgId, cargoId, request.pagado(), request.nota());
		return ResponseEntity.noContent().build();
	}

	static Set<Servicio> servicios(List<Servicio> lista) {
		return lista == null || lista.isEmpty() ? EnumSet.noneOf(Servicio.class) : EnumSet.copyOf(lista);
	}

	static Set<Adicional> adicionales(List<Adicional> lista) {
		return lista == null || lista.isEmpty() ? EnumSet.noneOf(Adicional.class) : EnumSet.copyOf(lista);
	}
}
