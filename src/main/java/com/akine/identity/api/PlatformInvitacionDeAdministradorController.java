package com.akine.identity.api;

import com.akine.identity.api.dto.CancelInvitacionRequest;
import com.akine.identity.api.dto.CorreoDeInvitacionRequest;
import com.akine.identity.api.dto.InvitacionResponse;
import com.akine.identity.application.ColaboradorInvitacionService;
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
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Invitaciones de administrador de un centro, desde la consola de plataforma (06/12/2026).
 *
 * <p>Mismo circuito que la invitacion del duenio en el alta: el invitado recibe el correo y la
 * membership ORG_ADMIN nace cuando acepta. Solo invitaciones ORG_ADMIN de alcance organizacion;
 * las de otros roles las maneja el centro. El correo de una cuenta ya activa no se cambia aca:
 * es el usuario con el que la persona entra a todos sus centros.
 */
@RestController
@RequestMapping(path = "/api/v1/platform/organizations/{orgId}/invitaciones-de-administrador",
		produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Plataforma",
		description = "Administracion de la plataforma: acceso de soporte y roles globales")
public class PlatformInvitacionDeAdministradorController {

	private final ColaboradorInvitacionService invitaciones;
	private final TenantContextHolder tenantContextHolder;

	public PlatformInvitacionDeAdministradorController(
			ColaboradorInvitacionService invitaciones, TenantContextHolder tenantContextHolder) {
		this.invitaciones = invitaciones;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(operationId = "listInvitacionesDeAdministradorEnPlataforma",
			summary = "Invitaciones de administrador pendientes de un centro",
			description = "Las mas nuevas primero. Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Invitaciones pendientes",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = InvitacionResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<InvitacionResponse>> listar(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId) {
		exigirPlataforma();
		return ResponseEntity.ok(invitaciones.administradoresPendientesDesdePlataforma(orgId).stream()
				.map(InvitacionResponse::de)
				.toList());
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "invitarAdministradorEnPlataforma",
			summary = "Invitar a un administrador del centro",
			description = "Manda la invitacion como ORG_ADMIN de toda la organizacion. Ya es miembro o ya "
					+ "tiene una invitacion pendiente: 409.")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Invitacion enviada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = InvitacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Correo invalido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Ya es miembro o ya tiene una invitacion pendiente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<InvitacionResponse> invitar(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Valid @RequestBody CorreoDeInvitacionRequest request) {
		long actor = exigirPlataforma();
		return ResponseEntity.status(HttpStatus.CREATED).body(InvitacionResponse.de(
				invitaciones.invitarDuenioDesdePlataforma(orgId, request.email(), actor)));
	}

	@PostMapping("/{invitacionId}/reenvio")
	@Operation(operationId = "reenviarInvitacionDeAdministradorEnPlataforma",
			summary = "Reenviar una invitacion de administrador",
			description = "Rota el enlace y vuelve a mandar el correo; el enlace anterior deja de servir.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Invitacion reenviada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = InvitacionResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No es una invitacion de administrador de ese centro",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La invitacion ya no esta pendiente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<InvitacionResponse> reenviar(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador de la invitacion", example = "5") @PathVariable long invitacionId) {
		long actor = exigirPlataforma();
		return ResponseEntity.ok(InvitacionResponse.de(
				invitaciones.reenviarAdministradorDesdePlataforma(orgId, invitacionId, actor)));
	}

	@PostMapping(path = "/{invitacionId}/cancelacion", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cancelarInvitacionDeAdministradorEnPlataforma",
			summary = "Cancelar una invitacion de administrador",
			description = "Motivo obligatorio. El enlace deja de servir.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Invitacion cancelada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = InvitacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta el motivo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No es una invitacion de administrador de ese centro",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La invitacion ya no esta pendiente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<InvitacionResponse> cancelar(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador de la invitacion", example = "5") @PathVariable long invitacionId,
			@Valid @RequestBody CancelInvitacionRequest request) {
		long actor = exigirPlataforma();
		return ResponseEntity.ok(InvitacionResponse.de(invitaciones.cancelarAdministradorDesdePlataforma(
				orgId, invitacionId, actor, request.reason())));
	}

	@PutMapping(path = "/{invitacionId}/correo", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cambiarCorreoDeInvitacionDeAdministradorEnPlataforma",
			summary = "Corregir el correo de una invitacion de administrador",
			description = "Cancela la invitacion pendiente y emite una nueva al correo correcto, todo o nada. "
					+ "Devuelve la invitacion nueva.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Invitacion nueva enviada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = InvitacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Correo invalido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No es una invitacion de administrador de ese centro",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Ya no esta pendiente, o el correo nuevo ya es miembro o ya esta invitado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<InvitacionResponse> cambiarCorreo(
			@Parameter(description = "Identificador del centro", example = "1") @PathVariable long orgId,
			@Parameter(description = "Identificador de la invitacion", example = "5") @PathVariable long invitacionId,
			@Valid @RequestBody CorreoDeInvitacionRequest request) {
		long actor = exigirPlataforma();
		return ResponseEntity.ok(InvitacionResponse.de(
				invitaciones.cambiarCorreoDeAdministradorDesdePlataforma(orgId, invitacionId, request.email(), actor)));
	}

	private long exigirPlataforma() {
		IdentityApiActor actor = IdentityApiActor.current(tenantContextHolder);
		if (!actor.platformAdmin()) {
			throw new AccessDeniedException("Operacion reservada a la administracion de plataforma");
		}
		return actor.accountId();
	}
}
