package com.akine.clinical.api;

import com.akine.clinical.api.dto.EditarMetaDelCasoRequest;
import com.akine.clinical.api.dto.MetaDelCasoResponse;
import com.akine.clinical.api.dto.RegistrarMetaDelCasoRequest;
import com.akine.clinical.application.MetaDelCasoService;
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
 * Metas del caso (V95, contrato 0.239.0): el valor al que se quiere llevar una medida del
 * catalogo, por lado. La pestana Evolucion las dibuja sobre la serie de la medida.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/casos/{casoId}/metas",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Metas del caso", description = "Valores objetivo de las medidas de un caso clinico")
class MetasDelCasoController {

	private final MetaDelCasoService metas;
	private final ClinicalApiActor apiActor;

	MetasDelCasoController(MetaDelCasoService metas, ClinicalApiActor apiActor) {
		this.metas = metas;
		this.apiActor = apiActor;
	}

	@GetMapping
	@Operation(
			operationId = "listarMetasDelCaso",
			summary = "Metas vivas de un caso",
			description = """
					Las metas vivas del caso, con el nombre y la unidad de su medida. Exige \
					hc:read mas relacion asistencial o motivo declarado, y queda auditada.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Metas vivas del caso",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = MetaDelCasoResponse.class)))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:read, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<MetaDelCasoResponse> listar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		return metas.listar(apiActor.current(), consultorioId, casoId, justificacion).stream()
				.map(MetaDelCasoResponse::from)
				.toList();
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "registrarMetaDelCaso",
			summary = "Registrar una meta del caso",
			description = """
					UNA META VIVA POR MEDIDA Y LADO: si ya hay una, 409 meta-del-caso-duplicada \
					con metaExistenteId, y lo que corresponde es editarla.

					La medida tiene que ser del catalogo del centro (o global), estar vigente \
					(si no, 409 medicion-definicion-inactiva) y ser NUMERICO o ESCALA; el valor \
					tiene que caer dentro de su rango (si no, 400).

					Exige hc:write mas relacion asistencial o motivo declarado, con el caso \
					ACTIVO (cerrado: 409 caso-clinico-cerrado). Se audita sin el valor.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Meta registrada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = MetaDelCasoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Cuerpo invalido, medida no numerica o valor fuera de rango",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant, o la medida no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Ya hay una meta para esa medida y ese lado, la medida esta dada de baja, o el caso esta cerrado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<MetaDelCasoResponse> registrar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Valid @RequestBody RegistrarMetaDelCasoRequest request,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		MetaDelCasoResponse cuerpo = MetaDelCasoResponse.from(metas.crear(
				apiActor.current(), consultorioId, casoId, request.definicionId(),
				request.lateralidad(), request.valor(), request.fechaObjetivo(), justificacion));
		return ResponseEntity.status(HttpStatus.CREATED).body(cuerpo);
	}

	@PutMapping(path = "/{metaId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "editarMetaDelCaso",
			summary = "Editar el valor y la fecha de una meta",
			description = """
					Reemplaza valor y fecha objetivo. La medida y el lado no cambian: eso es otra \
					meta. expectedVersion vieja: 409. Mismos permisos que el alta.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Meta editada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = MetaDelCasoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Cuerpo invalido o valor fuera de rango",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant, o la meta no existe o se saco",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version quedo vieja o el caso esta cerrado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public MetaDelCasoResponse editar(

			@Parameter(description = "Sede del contexto", example = "7")
			@PathVariable long consultorioId,

			@Parameter(description = "Caso clinico", example = "17")
			@PathVariable long casoId,

			@Parameter(description = "Meta", example = "5")
			@PathVariable long metaId,

			@Valid @RequestBody EditarMetaDelCasoRequest request,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		return MetaDelCasoResponse.from(metas.editar(apiActor.current(), consultorioId, casoId,
				metaId, request.valor(), request.fechaObjetivo(), request.expectedVersion(),
				justificacion));
	}

	@DeleteMapping(path = "/{metaId}")
	@Operation(
			operationId = "sacarMetaDelCaso",
			summary = "Sacar una meta del caso",
			description = """
					Baja logica: la meta deja de estar viva y queda en la historia. Mismos \
					permisos que el alta.""")
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Meta sacada"),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto, sin hc:write, o sin relacion asistencial ni motivo "
							+ "declarado (justificacion-de-acceso-requerida)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La sede no es la del contexto, o el caso no existe o es de otro tenant, o la meta no existe o ya se saco",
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

			@Parameter(description = "Meta", example = "5")
			@PathVariable long metaId,

			@Parameter(description = AccesoClinicoHeaders.JUSTIFICACION_DOC)
			@RequestHeader(name = AccesoClinicoHeaders.JUSTIFICACION, required = false)
			String justificacion) {

		metas.sacar(apiActor.current(), consultorioId, casoId, metaId, justificacion);
		return ResponseEntity.noContent().build();
	}
}
