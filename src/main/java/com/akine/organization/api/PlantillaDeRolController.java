package com.akine.organization.api;

import com.akine.organization.api.dto.GuardarPlantillaDeRolRequest;
import com.akine.organization.api.dto.PlantillaDeRolResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.PlantillaDeRolService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Plantilla de permisos por rol (04/12/2026). Leerla y cambiarla exige {@code tenant:update}: solo
 * el ORG_ADMIN decide que puede hacer cada rol en su centro.
 */
@RestController
@RequestMapping(
		path = "/api/v1/organizations/{orgId}/roles/{roleCode}/plantilla",
		produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Colaboradores",
		description = "Vinculos de las cuentas con la organizacion, sus roles y sus permisos")
public class PlantillaDeRolController {

	private final PlantillaDeRolService servicio;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlantillaDeRolController(
			PlantillaDeRolService servicio,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.servicio = servicio;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(
			operationId = "getPlantillaDeRol",
			summary = "Permisos que tiene un rol en el centro",
			description = """
					Requiere tenant:update (solo el ORG_ADMIN). Solo ADMINISTRATIVO (secretaria) y \
					PROFESIONAL tienen plantilla; otro rol es 400. Devuelve los permisos configurables \
					del rol, agrupados por pantalla, con lo que tiene hoy y lo que tiene por defecto. \
					Un centro que nunca la cambio responde la plantilla por defecto con version 0.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Plantilla del rol",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PlantillaDeRolResponse.class))),
			@ApiResponse(responseCode = "400", description = "El rol no tiene plantilla configurable",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PlantillaDeRolResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Rol", example = "ADMINISTRATIVO") @PathVariable String roleCode) {
		exigirAdministrador(orgId);
		return ResponseEntity.ok(PlantillaDeRolResponse.from(servicio.ver(orgId, roleCode)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "guardarPlantillaDeRol",
			summary = "Elegir los permisos de un rol en el centro",
			description = """
					Requiere tenant:update (solo el ORG_ADMIN). Reemplaza la seleccion entera: los \
					permisos configurables que no vienen quedan desmarcados. Vale desde el proximo \
					pedido de cada persona con ese rol; los permisos adicionales otorgados a una \
					persona siguen valiendo.

					400 validation-error si un permiso no se configura para el rol o falta el que \
					necesita (la propiedad problemas los lista). La version enviada se compara antes \
					de mutar; si quedo vieja, 409 concurrent-modification.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Plantilla guardada, con la version nueva",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PlantillaDeRolResponse.class))),
			@ApiResponse(responseCode = "400", description = "Rol sin plantilla, o seleccion que no se puede guardar",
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
	public ResponseEntity<PlantillaDeRolResponse> guardar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Rol", example = "ADMINISTRATIVO") @PathVariable String roleCode,
			@Valid @RequestBody GuardarPlantillaDeRolRequest request) {
		ApiActor actor = exigirAdministrador(orgId);
		return ResponseEntity.ok(PlantillaDeRolResponse.from(servicio.guardar(
				orgId, roleCode, request.permisos(), request.version(), actor.accountId())));
	}

	@DeleteMapping
	@Operation(
			operationId = "restablecerPlantillaDeRol",
			summary = "Volver a la plantilla por defecto de un rol",
			description = """
					Requiere tenant:update (solo el ORG_ADMIN). Borra lo que el centro cambio y \
					responde la plantilla por defecto. Sin efecto si nunca se cambio. Queda en la \
					auditoria con la lista anterior.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Plantilla por defecto del rol",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PlantillaDeRolResponse.class))),
			@ApiResponse(responseCode = "400", description = "El rol no tiene plantilla configurable",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PlantillaDeRolResponse> restablecer(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Rol", example = "ADMINISTRATIVO") @PathVariable String roleCode) {
		ApiActor actor = exigirAdministrador(orgId);
		return ResponseEntity.ok(PlantillaDeRolResponse.from(
				servicio.restablecer(orgId, roleCode, actor.accountId())));
	}

	private ApiActor exigirAdministrador(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor;
	}
}
