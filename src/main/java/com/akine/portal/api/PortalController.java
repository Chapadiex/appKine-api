package com.akine.portal.api;

import com.akine.portal.api.dto.PortalClasesResponse;
import com.akine.portal.api.dto.PortalDisponibilidadRequest;
import com.akine.portal.api.dto.PortalHorarioResponse;
import com.akine.portal.api.dto.PortalInicioResponse;
import com.akine.portal.api.dto.PortalOfertaResponse;
import com.akine.portal.api.dto.PortalReservaRequest;
import com.akine.portal.api.dto.PortalTratamientoResponse;
import com.akine.portal.api.dto.PortalTurnoResponse;
import com.akine.portal.application.TratamientoYClasesDelPortalService;
import com.akine.portal.application.TurnosDelPortalService;
import com.akine.portal.application.TurnosDelPortalService.Cuando;
import com.akine.portal.domain.exception.PortalDatosInvalidosException;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * La API del propio paciente (diseno §5.5). <b>Ningun endpoint recibe un {@code personaId}</b>: la
 * persona sale de la cuenta, en {@code TitularDelPortal}. Un turno de otra persona es 404.
 */
@RestController
@RequestMapping(path = "/api/v1/portal",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Portal del paciente", description = "Turnos, tratamiento y clases del propio paciente")
@ApiResponses({
		@ApiResponse(responseCode = "403", description = "portal-sin-acceso: la cuenta no tiene un acceso activo",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
public class PortalController {

	private final TurnosDelPortalService turnos;
	private final TratamientoYClasesDelPortalService tratamientoYClases;
	private final PortalApiActor actor;

	public PortalController(TurnosDelPortalService turnos, TratamientoYClasesDelPortalService tratamientoYClases,
			PortalApiActor actor) {
		this.turnos = turnos;
		this.tratamientoYClases = tratamientoYClases;
		this.actor = actor;
	}

	@GetMapping("/inicio")
	@Operation(operationId = "getInicioDelPortal", summary = "Lo que el paciente ve al entrar")
	public PortalInicioResponse inicio() {
		return PortalInicioResponse.de(tratamientoYClases.inicio(actor.current()));
	}

	@GetMapping("/turnos")
	@Operation(operationId = "listarTurnosDelPortal", summary = "Turnos del paciente en todas las sedes",
			description = "PROXIMOS: los vivos del proximo ano, el mas cercano primero. PASADOS: los ultimos 180 dias, "
					+ "el mas nuevo primero, hasta 50.")
	public List<PortalTurnoResponse> listarTurnos(
			@Parameter(description = "PROXIMOS o PASADOS") @RequestParam(defaultValue = "PROXIMOS") Cuando cuando) {
		return turnos.listar(actor.current(), cuando).stream().map(PortalTurnoResponse::de).toList();
	}

	@GetMapping("/ofertas")
	@Operation(operationId = "listarOfertasDelPortal", summary = "Servicios que el paciente puede reservar")
	public List<PortalOfertaResponse> ofertas() {
		return turnos.ofertas(actor.current()).stream().map(PortalOfertaResponse::de).toList();
	}

	@PostMapping(path = "/disponibilidad", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "buscarDisponibilidadDelPortal", summary = "Horarios libres de un servicio",
			description = "Recorta las fechas a la ventana del centro: desde la anticipacion minima hasta los dias "
					+ "hacia adelante. Hasta 60 horarios.")
	@ApiResponses({
			@ApiResponse(responseCode = "409", description = "portal-oferta-no-reservable",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public List<PortalHorarioResponse> disponibilidad(@Valid @RequestBody PortalDisponibilidadRequest r) {
		return turnos.disponibilidad(actor.current(), r.ofertaId(), r.desde(), r.hasta(), r.profesionalId())
				.stream().map(PortalHorarioResponse::de).toList();
	}

	@PostMapping(path = "/turnos", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "reservarTurnoDelPortal", summary = "Reservar un turno",
			description = "Idempotency-Key obligatoria. Nunca sobreturno: sin lugar es 409 slot-no-disponible.")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Turno reservado"),
			@ApiResponse(responseCode = "409", description = "portal-oferta-no-reservable, portal-fuera-de-ventana, "
					+ "portal-tope-de-turnos, portal-plan-sin-sesiones, slot-no-disponible, slot-completo o recurso-ocupado",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PortalTurnoResponse> reservar(
			@RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody PortalReservaRequest r) {
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
			throw new PortalDatosInvalidosException("Falta el encabezado Idempotency-Key");
		}
		return ResponseEntity.status(HttpStatus.CREATED).body(PortalTurnoResponse.de(
				turnos.reservar(actor.current(), r.ofertaId(), r.inicio(), r.profesionalId(), idempotencyKey)));
	}

	@PostMapping("/turnos/{turnoId}/cancelacion")
	@Operation(operationId = "cancelarTurnoDelPortal", summary = "Cancelar un turno propio")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Cancelado"),
			@ApiResponse(responseCode = "404", description = "El turno no existe o es de otra persona",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "portal-cancelacion-fuera-de-plazo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> cancelar(@PathVariable long turnoId) {
		turnos.cancelar(actor.current(), turnoId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/tratamientos")
	@Operation(operationId = "listarTratamientosDelPortal", summary = "Tratamientos en curso, sin contenido clinico")
	public List<PortalTratamientoResponse> tratamientos() {
		return tratamientoYClases.tratamientos(actor.current()).stream().map(PortalTratamientoResponse::de).toList();
	}

	@GetMapping("/clases")
	@Operation(operationId = "listarClasesDelPortal", summary = "Inscripciones, asistencias y pases")
	public PortalClasesResponse clases() {
		return PortalClasesResponse.de(tratamientoYClases.clases(actor.current()));
	}
}
