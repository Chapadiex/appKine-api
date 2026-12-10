package com.akine.clinical.api;

import com.akine.clinical.api.dto.ActividadDelCasoResponse;
import com.akine.clinical.api.dto.EditarActividadDelCasoRequest;
import com.akine.clinical.api.dto.RegistrarActividadDelCasoRequest;
import com.akine.clinical.application.ActividadDelCasoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Actividades del paciente en el caso (D4, V96, contrato 0.239.0): hasta 3 cosas que quiere
 * recuperar. El valor de 0 a 10 de cada sesion se carga en la sesion.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/casos/{casoId}/actividades",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Actividades del caso",
		description = "Actividades que el paciente quiere recuperar en un caso clinico")
class ActividadesDelCasoController {

	private final ActividadDelCasoService actividades;
	private final ClinicalApiActor apiActor;

	ActividadesDelCasoController(ActividadDelCasoService actividades, ClinicalApiActor apiActor) {
		this.actividades = actividades;
		this.apiActor = apiActor;
	}

	@GetMapping
	@Operation(
			operationId = "listarActividadesDelCaso",
			summary = "Actividades vivas de un caso",
			description = """
					Las actividades vivas del caso, por orden. Exige hc:read mas relacion \
					asistencial o motivo declarado, y queda auditada.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Actividades vivas del caso",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = ActividadDelCasoResponse.class)))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:read, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ActividadDelCasoResponse> listar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		return actividades.listar(apiActor.current(), consultorioId, casoId, justificacion)
				.stream()
				.map(ActividadDelCasoResponse::from)
				.toList();
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "registrarActividadDelCaso",
			summary = "Registrar una actividad del caso",
			description = """
					HASTA 3 ACTIVIDADES VIVAS POR CASO: la cuarta responde 409 \
					actividades-del-caso-completas. Hay que sacar una antes. El nombre es unico \
					entre las vivas (sin mirar mayusculas ni tildes): repetido, 409 \
					actividad-del-caso-duplicada.

					Exige hc:write mas relacion asistencial o motivo declarado, con el caso \
					ACTIVO. Se audita sin el nombre.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Actividad registrada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ActividadDelCasoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Cuerpo invalido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Ya hay 3 actividades, el nombre se repite, o el caso esta cerrado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ActividadDelCasoResponse> registrar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Valid @RequestBody RegistrarActividadDelCasoRequest request,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		ActividadDelCasoResponse cuerpo = ActividadDelCasoResponse.from(actividades.crear(
				apiActor.current(), consultorioId, casoId, request.nombre(), justificacion));
		return ResponseEntity.status(HttpStatus.CREATED).body(cuerpo);
	}

	@PutMapping(path = "/{actividadId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "editarActividadDelCaso",
			summary = "Cambiar el nombre de una actividad",
			description = """
					Los valores ya cargados en las sesiones quedan con la actividad. \
					expectedVersion vieja: 409. Mismos permisos que el alta.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Actividad editada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ActividadDelCasoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Cuerpo invalido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant, o la actividad no existe o se saco",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El nombre se repite, la version quedo vieja o el caso esta cerrado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ActividadDelCasoResponse editar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Parameter(description = "Actividad", example = "3")
			@PathVariable long actividadId,

			@Valid @RequestBody EditarActividadDelCasoRequest request,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		return ActividadDelCasoResponse.from(actividades.renombrar(apiActor.current(),
				consultorioId, casoId, actividadId, request.nombre(), request.expectedVersion(),
				justificacion));
	}

	@DeleteMapping(path = "/{actividadId}")
	@Operation(
			operationId = "sacarActividadDelCaso",
			summary = "Sacar una actividad del caso",
			description = """
					Baja logica: deja lugar para otra, y sus valores en las sesiones se \
					conservan. Mismos permisos que el alta.""")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Actividad sacada"),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant, o la actividad no existe o ya se saco",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El caso esta cerrado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<Void> sacar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Parameter(description = "Actividad", example = "3")
			@PathVariable long actividadId,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		actividades.sacar(apiActor.current(), consultorioId, casoId, actividadId, justificacion);
		return ResponseEntity.noContent().build();
	}
}
