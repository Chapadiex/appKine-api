package com.akine.organization.api;

import com.akine.organization.api.dto.ConsultorioResponse;
import com.akine.organization.api.dto.EdicionDeSedeDesdePlataformaRequest;
import com.akine.organization.api.dto.MembershipResponse;
import com.akine.organization.api.dto.OrganizationResponse;
import com.akine.organization.api.dto.UpdateOrganizationRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ConsultorioEstadoFiltro;
import com.akine.organization.application.ConsultorioService;
import com.akine.organization.application.MembershipService;
import com.akine.organization.application.OrganizationService;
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
import java.util.Comparator;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Datos de un centro, sus sedes y sus administradores, para la consola de plataforma
 * (06/12/2026).
 *
 * <p><b>Revierte para la plataforma lo que DP-43 (U-15) le negaba:</b> por decision del usuario
 * del 06/12/2026, la administracion de plataforma corrige nombre, datos fiscales y zona horaria
 * del centro y de sus sedes desde Gestionar, sin acceso de soporte. Toda edicion queda auditada
 * con la cuenta de plataforma como actor. El {@code PATCH /organizations/{orgId}} del centro
 * sigue reservado a su ORG_ADMIN.
 */
@RestController
@RequestMapping(path = "/api/v1/platform/organizations/{orgId}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Plataforma",
		description = "Administracion de la plataforma: acceso de soporte y roles globales")
public class PlatformCentroDatosController {

	private final OrganizationService organizationService;
	private final ConsultorioService consultorioService;
	private final MembershipService membershipService;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlatformCentroDatosController(
			OrganizationService organizationService,
			ConsultorioService consultorioService,
			MembershipService membershipService,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.organizationService = organizationService;
		this.consultorioService = consultorioService;
		this.membershipService = membershipService;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping("/datos")
	@Operation(operationId = "getDatosDeCentroEnPlataforma",
			summary = "Datos de un centro, para la plataforma",
			description = "Nombre, slug, datos fiscales, zona horaria y version del centro. Reservado "
					+ "a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Datos del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = OrganizationResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe o esta dado de baja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<OrganizationResponse> datos(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId) {
		exigirPlataforma();
		return ResponseEntity.ok(OrganizationResponse.from(organizationService.find(orgId)));
	}

	@PatchMapping(path = "/datos", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "editarDatosDeCentroEnPlataforma",
			summary = "Editar los datos de un centro desde la plataforma",
			description = "Nombre, razon social, identificacion fiscal (un CUIT se valida con su digito "
					+ "verificador), domicilio fiscal y zona horaria IANA. El slug no se cambia. Los "
					+ "campos omitidos quedan como estan; la cadena vacia borra un dato fiscal. Version "
					+ "vieja: 409 concurrent-modification. Auditado con la cuenta de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Centro actualizado, con la version nueva",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = OrganizationResponse.class))),
			@ApiResponse(responseCode = "400", description = "Campos invalidos, CUIT mal formado o zona no IANA",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe o esta dado de baja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<OrganizationResponse> editarDatos(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Valid @RequestBody UpdateOrganizationRequest request) {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.ok(OrganizationResponse.from(organizationService.update(
				orgId, request.name(), request.timezone(),
				request.legalName(), request.taxId(), request.fiscalAddressLine(),
				request.version(), actor.accountId())));
	}

	@GetMapping("/sedes")
	@Operation(operationId = "listSedesDeCentroEnPlataforma",
			summary = "Sedes de un centro, para la plataforma",
			description = "Todas las sedes del centro, vigentes y dadas de baja, ordenadas por nombre.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Sedes del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = ConsultorioResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe o esta dado de baja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<ConsultorioResponse>> sedes(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId) {
		exigirPlataforma();
		return ResponseEntity.ok(organizationService.consultorios(orgId, ConsultorioEstadoFiltro.TODOS)
				.stream()
				.sorted(Comparator.comparing(s -> s.name().toLowerCase()))
				.map(ConsultorioResponse::from)
				.toList());
	}

	@PatchMapping(path = "/sedes/{consultorioId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "editarSedeDeCentroEnPlataforma",
			summary = "Corregir nombre y zona horaria de una sede desde la plataforma",
			description = "Version vieja: 409 concurrent-modification. Nombre repetido entre las sedes "
					+ "vigentes: 409. Sede dada de baja: 409. Auditado con la cuenta de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Sede actualizada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ConsultorioResponse.class))),
			@ApiResponse(responseCode = "400", description = "Campos invalidos o zona no IANA",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no es de ese centro",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Version vieja, nombre repetido o sede dada de baja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ConsultorioResponse> editarSede(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador de la sede", example = "2") @PathVariable long consultorioId,
			@Valid @RequestBody EdicionDeSedeDesdePlataformaRequest request) {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.ok(ConsultorioResponse.from(consultorioService.updateDesdePlataforma(
				orgId, consultorioId, request.name(), request.timezone(), request.version(),
				actor.accountId())));
	}

	@GetMapping("/administradores")
	@Operation(operationId = "listAdministradoresDeCentroEnPlataforma",
			summary = "Administradores vigentes de un centro, para la plataforma",
			description = "Memberships activas con rol ORG_ADMIN, con nombre y correo de la cuenta. Las "
					+ "invitaciones pendientes van por su propia ruta.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Administradores del centro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = MembershipResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El centro no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<MembershipResponse>> administradores(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId) {
		exigirPlataforma();
		return ResponseEntity.ok(membershipService.administradoresParaPlataforma(orgId).stream()
				.map(MembershipResponse::from)
				.toList());
	}

	private ApiActor exigirPlataforma() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return actor;
	}
}
