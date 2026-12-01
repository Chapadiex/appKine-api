package com.akine.portal.api;

import com.akine.portal.api.dto.ConfiguracionDelPortalResponse;
import com.akine.portal.api.dto.UpdateConfiguracionDelPortalRequest;
import com.akine.portal.application.ConfiguracionDelPortalService;
import com.akine.portal.application.ConfiguracionDelPortalService.ActualizacionDePolitica;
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
	private final PortalApiActor actor;

	public ConfiguracionDelPortalController(ConfiguracionDelPortalService servicio, PortalApiActor actor) {
		this.servicio = servicio;
		this.actor = actor;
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
