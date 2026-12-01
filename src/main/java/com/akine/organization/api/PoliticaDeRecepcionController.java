package com.akine.organization.api;

import com.akine.organization.api.dto.PoliticaDeRecepcionResponse;
import com.akine.organization.api.dto.UpdatePoliticaDeRecepcionRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PoliticaDeRecepcionService;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cobro previo por centro. Leerlo alcanza con ser miembro vigente (la recepcion lo necesita para
 * saber si bloquea); cambiarlo exige {@code tenant:update}: solo el ORG_ADMIN.
 */
@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/recepcion", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Recepcion del centro", description = "Si el centro cobra antes de atender, y con que fuerza")
public class PoliticaDeRecepcionController {

	private final PoliticaDeRecepcionService servicio;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PoliticaDeRecepcionController(
			PoliticaDeRecepcionService servicio,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.servicio = servicio;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(
			operationId = "getPoliticaDeRecepcion",
			summary = "Como recibe el centro a sus pacientes",
			description = "El modo de cobro previo, valido para todas las sedes y servicios. Requiere ser "
					+ "miembro vigente. Un centro que nunca lo edito responde APAGADO con version 0.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Politica de recepcion",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PoliticaDeRecepcionResponse.class))),
			@ApiResponse(responseCode = "403", description = "No hay sesion autenticada o falta el contexto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PoliticaDeRecepcionResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireMember(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(PoliticaDeRecepcionResponse.from(servicio.ver(orgId)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "updatePoliticaDeRecepcion",
			summary = "Elegir si el centro cobra antes de atender",
			description = """
					Requiere tenant:update (solo el ORG_ADMIN). El cambio vale desde la proxima \
					transicion de cada recepcion: no modifica las que ya pasaron a la sala de espera.

					La version enviada se compara antes de mutar; si quedo vieja, 409 \
					concurrent-modification.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Politica actualizada, con la version nueva",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PoliticaDeRecepcionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta el modo o la version",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja: releer y reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PoliticaDeRecepcionResponse> actualizar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody UpdatePoliticaDeRecepcionRequest request) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(PoliticaDeRecepcionResponse.from(servicio.actualizar(
				orgId, request.cobroPrevio(), request.version(), actor.accountId())));
	}
}
