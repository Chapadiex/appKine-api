package com.akine.encounter.api;

import com.akine.encounter.api.dto.EvolucionDeEpisodiosResponse;
import com.akine.encounter.api.dto.EvolucionDeLaPersonaResponse;
import com.akine.encounter.application.EvolucionDelPacienteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La pestana Evolucion del paciente: resumen de sus casos y comparacion de dos episodios. */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Evolucion del paciente",
		description = "Resumen de los casos de una historia clinica y comparacion de episodios")
class EvolucionDelPacienteController {

	private static final String JUSTIFICACION = "X-Justificacion-Acceso";
	private static final String JUSTIFICACION_DESCRIPCION = "Motivo declarado del acceso (DP-03). "
			+ "Obligatorio sin relacion asistencial con el paciente. Viaja en cabecera para no quedar en "
			+ "los logs de un proxy, y queda auditado";

	private final EvolucionDelPacienteService evolucion;
	private final EncounterApiActor apiActor;

	EvolucionDelPacienteController(EvolucionDelPacienteService evolucion, EncounterApiActor apiActor) {
		this.evolucion = evolucion;
		this.apiActor = apiActor;
	}

	@GetMapping("/historias/{historiaClinicaId}/evolucion")
	@Operation(
			operationId = "verEvolucionDeLaPersona",
			summary = "Resumen de los casos de una historia en la sede",
			description = """
					Por cada caso de la historia en la sede (activos primero, luego por apertura \
					descendente) da el problema (zona y lado mas frecuentes del dolor), estado, \
					fechas, sesiones presentes, dolor inicial y final, profesional principal, hasta \
					seis medidas con su primer y ultimo valor y, si lo hay, el caso cerrado anterior \
					con el mismo problema para comparar.

					SE CALCULA AL LEER Y NO SE GUARDA NADA. Describe, no indica conducta.

					EXIGE hc:read Y RELACION ASISTENCIAL O JUSTIFICACION, como la historia clinica. \
					Toda lectura se audita (EVOLUCION_DEL_PACIENTE_CONSULTADA), sin texto clinico.

					Con la pestana apagada en el despliegue responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Resumen de los casos",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = EvolucionDeLaPersonaResponse.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo, sin hc:read, o sin relacion asistencial "
							+ "ni justificacion (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede o la historia no existen o son de otro tenant, o la pestana "
							+ "esta apagada",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<EvolucionDeLaPersonaResponse> resumen(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Historia clinica", example = "12")
			@PathVariable long historiaClinicaId,

			@Parameter(description = JUSTIFICACION_DESCRIPCION)
			@RequestHeader(name = JUSTIFICACION, required = false) String justificacion) {

		return ResponseEntity.ok(EvolucionDeLaPersonaResponse.de(
				evolucion.resumen(apiActor.current(), consultorioId, historiaClinicaId, justificacion)));
	}

	@GetMapping("/casos/{casoId}/evolucion/comparacion")
	@Operation(
			operationId = "compararEpisodios",
			summary = "Compara dos casos de la misma historia",
			description = """
					Alinea el dolor y las medidas de los dos casos por numero de sesion presente \
					(1, 2, 3...), no por fecha. Las medidas son solo las que estan en los dos casos, \
					con el mismo codigo y lado. Los dos casos tienen que ser de la misma historia.

					SE CALCULA AL LEER Y NO SE GUARDA NADA. Describe, no indica conducta.

					EXIGE hc:read Y RELACION ASISTENCIAL O JUSTIFICACION. Toda lectura se audita \
					(EVOLUCION_EPISODIOS_COMPARADOS), sin texto clinico.

					Con la pestana apagada en el despliegue responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Los dos episodios alineados",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = EvolucionDeEpisodiosResponse.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo, sin hc:read, o sin relacion asistencial "
							+ "ni justificacion (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede o alguno de los casos no existen, son de otro tenant o de "
							+ "otra historia, o la pestana esta apagada",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<EvolucionDeEpisodiosResponse> comparar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico pedido", example = "41")
			@PathVariable long casoId,

			@Parameter(description = "Caso de la misma historia con el que se compara", example = "17",
					required = true)
			@RequestParam("con") long con,

			@Parameter(description = JUSTIFICACION_DESCRIPCION)
			@RequestHeader(name = JUSTIFICACION, required = false) String justificacion) {

		return ResponseEntity.ok(EvolucionDeEpisodiosResponse.de(
				evolucion.comparar(apiActor.current(), consultorioId, casoId, con, justificacion)));
	}
}
