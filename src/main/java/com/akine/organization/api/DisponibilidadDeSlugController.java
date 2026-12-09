package com.akine.organization.api;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.akine.organization.api.dto.DisponibilidadDeSlugResponse;
import com.akine.organization.application.OrganizationService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Chequeo en vivo del subdominio que se propone en la landing (docs/diseno/multitenant-subdominios.md §3.3). */
@RestController
@Tag(name = "Pedidos de prueba", description = "Prueba gratis de 30 dias pedida desde la landing")
public class DisponibilidadDeSlugController {

	private final OrganizationService organizationService;

	public DisponibilidadDeSlugController(OrganizationService organizationService) {
		this.organizationService = organizationService;
	}

	@GetMapping(path = "/api/v1/public/slugs/{slug}/disponibilidad", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "consultarDisponibilidadDeSlug",
			summary = "Si un subdominio esta libre para un centro nuevo",
			description = """
					Publico, sin sesion y limitado por IP (cupo general, contado por la ruta y no por el \
					slug). Normaliza lo tipeado como el alta (minusculas, sin acentos) y dice si se puede \
					pedir. Consultivo: no reserva nada; otro puede tomarlo antes del alta. Que un \
					subdominio esta ocupado lo averigua cualquiera tipeandolo: no revela nada del centro.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Disponibilidad",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DisponibilidadDeSlugResponse.class))),
			@ApiResponse(responseCode = "429", description = "Demasiadas consultas desde esta direccion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<DisponibilidadDeSlugResponse> disponibilidad(@PathVariable String slug) {
		return ResponseEntity.ok(DisponibilidadDeSlugResponse.de(organizationService.disponibilidad(slug)));
	}
}
