package com.akine.portal.api;

import com.akine.portal.api.dto.ConfiguracionDelPortalResponse;
import com.akine.portal.api.dto.UpdateConfiguracionDelPortalRequest;
import com.akine.portal.application.ConfiguracionDelPortalService;
import com.akine.portal.application.ConfiguracionDelPortalService.ActualizacionDePolitica;
import com.akine.portal.application.InvitacionEnBloqueService;
import com.akine.portal.api.dto.InvitacionEnBloqueResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;

@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/portal",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Portal del paciente - configuracion", description = "Reglas del portal de cada centro")
public class ConfiguracionDelPortalController {

	private final ConfiguracionDelPortalService servicio;
	private final InvitacionEnBloqueService enBloque;
	private final PortalApiActor actor;

	public ConfiguracionDelPortalController(ConfiguracionDelPortalService servicio,
			InvitacionEnBloqueService enBloque, PortalApiActor actor) {
		this.servicio = servicio;
		this.enBloque = enBloque;
		this.actor = actor;
	}

	@PostMapping("/invitacion-en-bloque")
	@Operation(operationId = "iniciarInvitacionEnBloque", summary = "Invitar a los pacientes actuales",
			description = "Requiere tenant:update y el portal prendido. Invita en segundo plano, por tandas, a "
					+ "todos los pacientes vigentes con correo y documento que no tengan acceso.")
	@ApiResponses({
			@ApiResponse(responseCode = "202", description = "Pedido en curso"),
			@ApiResponse(responseCode = "409", description = "portal-apagado o portal-invitacion-en-bloque-en-curso",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<InvitacionEnBloqueResponse> iniciarEnBloque(@PathVariable long orgId) {
		return ResponseEntity.accepted().body(InvitacionEnBloqueResponse.de(enBloque.iniciar(actor.current(), orgId)));
	}

	@GetMapping("/invitacion-en-bloque")
	@Operation(operationId = "getInvitacionEnBloque", summary = "El ultimo pedido de invitacion en bloque",
			description = "Requiere tenant:update. 204 si el centro nunca lo pidio.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Ultimo pedido con sus contadores"),
			@ApiResponse(responseCode = "204", description = "Nunca se pidio")})
	public ResponseEntity<InvitacionEnBloqueResponse> ultimoEnBloque(@PathVariable long orgId) {
		return enBloque.ultimo(actor.current(), orgId)
				.map(p -> ResponseEntity.ok(InvitacionEnBloqueResponse.de(p)))
				.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@GetMapping
	@Operation(operationId = "getConfiguracionDelPortal", summary = "Reglas del portal del paciente",
			description = "Requiere tenant:update. Un centro que nunca lo configuro responde apagado y version 0.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Configuracion"),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Otra organizacion",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ConfiguracionDelPortalResponse leer(@PathVariable long orgId) {
		return ConfiguracionDelPortalResponse.de(servicio.leer(actor.current(), orgId));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "updateConfiguracionDelPortal", summary = "Cambiar las reglas del portal",
			description = "Reemplazo completo, con la version leida. Requiere tenant:update.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Configuracion con la version nueva"),
			@ApiResponse(responseCode = "400", description = "Valores fuera de rango u oferta ajena o inactiva",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin tenant:update",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Otra organizacion",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ConfiguracionDelPortalResponse actualizar(@PathVariable long orgId,
			@Valid @RequestBody UpdateConfiguracionDelPortalRequest r) {
		ActualizacionDePolitica cambio = new ActualizacionDePolitica(r.habilitado(), r.invitarAlActivar(),
				r.anticipacionMinimaHoras(), r.cancelacionHastaHoras(), r.maxTurnosFuturos(),
				r.diasHaciaAdelante(), new HashSet<>(r.ofertasReservables()));
		return ConfiguracionDelPortalResponse.de(servicio.actualizar(actor.current(), orgId, cambio, r.version()));
	}
}
