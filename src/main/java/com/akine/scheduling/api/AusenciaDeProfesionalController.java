package com.akine.scheduling.api;

import com.akine.scheduling.api.dto.PoliticaDeAgendaRequest;
import com.akine.scheduling.api.dto.PoliticaDeAgendaResponse;
import com.akine.scheduling.api.dto.ReasignacionEnLoteResponse;
import com.akine.scheduling.api.dto.ReasignarTurnosEnLoteRequest;
import com.akine.scheduling.application.PoliticaDeAgendaService;
import com.akine.scheduling.application.ReasignacionEnLoteService;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lo que la agenda necesita cuando un profesional falta (RQ-CAL-01, RQ-CAL-02) y la politica de
 * sobreturnos de la sede (RQ-CAL-04). Diseno: {@code docs/diseno/AKINE-calendario-ausencia.md}.
 *
 * <p>Controller aparte y no dentro de {@link TurnoController}: son dos servicios nuevos y la cancelacion
 * en lote, que es la otra salida de una ausencia, ya vive alla.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}",
		produces = {MediaType.APPLICATION_JSON_VALUE, "application/problem+json"})
@Tag(name = "Turnos", description = "Reserva de slots con revalidacion atomica e idempotencia (M12)")
public class AusenciaDeProfesionalController {

	private final ReasignacionEnLoteService reasignacionEnLote;
	private final PoliticaDeAgendaService politicaDeAgenda;
	private final SchedulingApiActor apiActor;

	public AusenciaDeProfesionalController(
			ReasignacionEnLoteService reasignacionEnLote,
			PoliticaDeAgendaService politicaDeAgenda,
			SchedulingApiActor apiActor) {
		this.reasignacionEnLote = reasignacionEnLote;
		this.politicaDeAgenda = politicaDeAgenda;
		this.apiActor = apiActor;
	}

	@PostMapping("/turnos/reasignacion-en-lote")
	@Operation(
			operationId = "reasignarTurnosEnLote",
			summary = "Pasar varios turnos a otro profesional, a la misma hora",
			description = """
					Para los turnos de un profesional que falta. Cada turno se mueve **por separado**, con los \
					mismos controles, evento, auditoria y aviso (`TURNO_REPROGRAMADO`) que `reprogramarTurno`: \
					el destino tiene que estar habilitado para el servicio, atender a esa hora y tener lugar.

					`profesionalesDestino` va en orden de preferencia: cada turno queda con el primero que puede. \
					Un turno sin lugar con ninguno vuelve `SIN_LUGAR` y **no se toca**. Un rechazo no deshace los \
					demas. Cada turno reasignado dice si el aviso al paciente quedo en cola o si no tiene correo.

					Hasta 200 turnos por pedido. Exige `turno:manage` con alcance de sede: con alcance propio los \
					items vuelven `RECHAZADO` con `forbidden`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Un resultado por turno"),
			@ApiResponse(responseCode = "400", description = "Lote vacio o de mas de 200, sin profesionales de destino o sin motivo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin contexto de trabajo activo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ReasignacionEnLoteResponse> reasignarEnLote(
			@PathVariable long consultorioId,
			@RequestBody @Valid ReasignarTurnosEnLoteRequest request) {

		return ResponseEntity.ok(ReasignacionEnLoteResponse.de(reasignacionEnLote.reasignar(
				apiActor.current(), consultorioId,
				request.items().stream()
						.map(item -> new ReasignacionEnLoteService.Item(item.turnoId(), item.expectedVersion()))
						.toList(),
				request.profesionalesDestino(), request.motivo())));
	}

	@GetMapping("/agenda/politica")
	@Operation(
			operationId = "verPoliticaDeAgenda",
			summary = "Ver la politica de agenda de la sede",
			description = """
					Cuantos sobreturnos admite una misma franja. `maxSobreturnosPorFranja` ausente = sin tope; \
					`0` = la sede no admite sobreturnos. Una sede que nunca la guardo responde sin tope y con \
					`version` 0. Exige `turno:read`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "La politica vigente"),
			@ApiResponse(responseCode = "403", description = "Sin `turno:read`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PoliticaDeAgendaResponse> verPolitica(@PathVariable long consultorioId) {
		return ResponseEntity.ok(PoliticaDeAgendaResponse.de(
				politicaDeAgenda.ver(apiActor.current(), consultorioId)));
	}

	@PutMapping("/agenda/politica")
	@Operation(
			operationId = "cambiarPoliticaDeAgenda",
			summary = "Cambiar la politica de agenda de la sede",
			description = """
					Fija cuantos sobreturnos admite una misma franja: ausente = sin tope, `0` = ninguno, hasta 20. \
					Vale desde el proximo sobreturno; los que ya existen no se tocan. Con el tope alcanzado, \
					reservar un sobreturno responde 409 `sobreturno-tope-alcanzado`.

					Exige `agenda:horario` con alcance de sede u organizacion; con alcance propio, 403. Queda en \
					la auditoria.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "La politica como quedo"),
			@ApiResponse(responseCode = "400", description = "Tope fuera de 0 a 20, o sin version",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `agenda:horario` sobre la sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version quedo vieja (`concurrent-modification`)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PoliticaDeAgendaResponse> cambiarPolitica(
			@PathVariable long consultorioId,
			@RequestBody @Valid PoliticaDeAgendaRequest request) {

		return ResponseEntity.ok(PoliticaDeAgendaResponse.de(politicaDeAgenda.cambiar(
				apiActor.current(), consultorioId, request.maxSobreturnosPorFranja(), request.expectedVersion())));
	}
}
