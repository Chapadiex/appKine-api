package com.akine.encounter.api;

import com.akine.encounter.api.dto.ActividadDeLaSesionResponse;
import com.akine.encounter.api.dto.ActividadesDeLaSesionRequest;
import com.akine.encounter.api.dto.ValorDeActividadRequest;
import com.akine.encounter.application.ActividadesDeSesionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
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

import java.util.List;

/**
 * Los valores de 0 a 10 de las actividades del caso en una sesion (D4, V96, contrato 0.239.0).
 *
 * <p>Mismas reglas que las mediciones: {@code sesion:register} en la sede, escribe quien presta
 * la atencion, y solo en BORRADOR. Cerrada, se corrige con la enmienda de la sesion
 * ({@code actividades} en el cuerpo), que deja la foto en la version.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/sesiones/{sesionId}/actividades",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Actividades de sesion",
		description = "Cuanto puede hacer el paciente cada actividad de su caso en una atencion")
class SesionActividadController {

	private final ActividadesDeSesionService actividades;
	private final EncounterApiActor apiActor;

	SesionActividadController(ActividadesDeSesionService actividades, EncounterApiActor apiActor) {
		this.actividades = actividades;
		this.apiActor = apiActor;
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "registrarActividadesDeLaSesion",
			summary = "Fijar los valores de las actividades en la sesion",
			description = """
					REEMPLAZA LA LISTA ENTERA: la actividad que no viene pierde su valor en esta \\
					sesion, y una lista vacia los borra a todos. Cada valor va de 0 (no puede) a \\
					10 (como antes); fuera de rango, 400.

					Solo actividades DEL CASO DE LA SESION: otra, una de otro caso o una sacada \\
					del caso que la sesion no tenia, 404 actividad-del-caso-no-accesible. Una \\
					sesion sin caso no admite ninguna.

					Solo en BORRADOR: cerrada, 409 sesion-cerrada, y se corrige por enmienda. \\
					Exige sesion:register en la sede y ser quien presta la atencion (409 \\
					sesion-ajena). Se audita como SESION_ACTIVIDADES_REGISTRADAS, sin valores.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Valores de la sesion como quedaron",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = ActividadDeLaSesionResponse.class)))),
			@ApiResponse(responseCode = "400",
					description = "Cuerpo invalido, valor fuera de 0 a 10 o actividad repetida",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin sesion:register en esa sede, o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede o la sesion no existen o son de otro tenant, o la "
							+ "actividad no es del caso de la sesion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "La sesion esta cerrada, o la atencion es de otro profesional",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ActividadDeLaSesionResponse> registrar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Sesion", example = "120")
			@PathVariable long sesionId,

			@Valid @RequestBody ActividadesDeLaSesionRequest request) {

		return actividades.registrar(apiActor.current(), consultorioId, sesionId,
						request.valores().stream().map(ValorDeActividadRequest::aDominio).toList())
				.stream()
				.map(ActividadDeLaSesionResponse::de)
				.toList();
	}

	@GetMapping
	@Operation(
			operationId = "listarActividadesDeLaSesion",
			summary = "Valores de las actividades en la sesion",
			description = """
					Los valores cargados en esta sesion, por orden de la actividad en el caso. \\
					Exige sesion:register en la sede, como leer la sesion.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Valores de la sesion",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = ActividadDeLaSesionResponse.class)))),
			@ApiResponse(responseCode = "403",
					description = "Sin sesion:register en esa sede, o sin contexto de trabajo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede o la sesion no existen o son de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ActividadDeLaSesionResponse> listar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Sesion", example = "120")
			@PathVariable long sesionId) {

		return actividades.listar(apiActor.current(), consultorioId, sesionId).stream()
				.map(ActividadDeLaSesionResponse::de)
				.toList();
	}
}
