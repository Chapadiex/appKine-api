package com.akine.portal.api;

import com.akine.portal.api.dto.AccesoAlPortalResponse;
import com.akine.portal.api.dto.RevocarAccesoAlPortalRequest;
import com.akine.portal.application.AccesoAlPortalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/personas/{personaId}/portal",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Portal del paciente - acceso", description = "Invitar, reenviar y revocar el acceso de una persona")
public class AccesoAlPortalController {

	private final AccesoAlPortalService servicio;
	private final PortalApiActor actor;

	public AccesoAlPortalController(AccesoAlPortalService servicio, PortalApiActor actor) {
		this.servicio = servicio;
		this.actor = actor;
	}

	@GetMapping
	@Operation(operationId = "getAccesoAlPortal", summary = "Acceso de la persona al portal",
			description = "Requiere paciente:read. Si no se la puede invitar, motivoSinInvitar dice por que.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Estado del acceso"),
			@ApiResponse(responseCode = "404", description = "La persona no existe en el centro",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public AccesoAlPortalResponse ver(@PathVariable long personaId) {
		return AccesoAlPortalResponse.de(servicio.estado(actor.current(), personaId));
	}

	@PostMapping
	@Operation(operationId = "invitarAlPortal", summary = "Invitar a la persona al portal",
			description = "Requiere paciente:manage. Manda el correo con el enlace; al aceptar se pide el documento.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Invitada"),
			@ApiResponse(responseCode = "409", description = "portal-apagado, persona-sin-perfil-paciente, "
					+ "portal-sin-email, portal-sin-documento, portal-ya-es-colaborador o portal-acceso-existente",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public AccesoAlPortalResponse invitar(@PathVariable long personaId) {
		return AccesoAlPortalResponse.de(servicio.invitar(actor.current(), personaId));
	}

	@PostMapping("/reenvio")
	@Operation(operationId = "reenviarInvitacionAlPortal", summary = "Volver a mandar la invitacion",
			description = "Requiere paciente:manage. El enlace anterior deja de servir.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Reenviada"),
			@ApiResponse(responseCode = "404", description = "No hay una invitacion pendiente",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public AccesoAlPortalResponse reenviar(@PathVariable long personaId) {
		return AccesoAlPortalResponse.de(servicio.reenviar(actor.current(), personaId));
	}

	@PostMapping(path = "/revocacion", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "revocarAccesoAlPortal", summary = "Quitar el acceso al portal",
			description = "Requiere paciente:manage y motivo. Si ya entro, pierde el acceso en el proximo pedido.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Revocado"),
			@ApiResponse(responseCode = "404", description = "La persona no tiene acceso",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public AccesoAlPortalResponse revocar(@PathVariable long personaId,
			@Valid @RequestBody RevocarAccesoAlPortalRequest request) {
		return AccesoAlPortalResponse.de(servicio.revocar(actor.current(), personaId, request.motivo()));
	}
}
