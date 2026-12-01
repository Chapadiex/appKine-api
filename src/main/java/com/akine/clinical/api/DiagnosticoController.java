package com.akine.clinical.api;

import com.akine.clinical.api.dto.AltaDeDiagnosticoRequest;
import com.akine.clinical.api.dto.DiagnosticoResponse;
import com.akine.clinical.application.DiagnosticoService;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Catalogo de diagnosticos para abrir casos clinicos: los del producto mas los del centro. */
@RestController
@RequestMapping(path = "/api/v1/diagnosticos")
@Tag(name = "Diagnosticos", description = "Catalogo de diagnosticos para abrir casos clinicos")
public class DiagnosticoController {

	private final DiagnosticoService service;
	private final ClinicalApiActor apiActor;

	public DiagnosticoController(DiagnosticoService service, ClinicalApiActor apiActor) {
		this.service = service;
		this.apiActor = apiActor;
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "listarDiagnosticos", summary = "Listar diagnosticos",
			description = "Los del producto y los que agrego el centro, por nombre. Alcanza con el contexto.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Diagnosticos visibles",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = DiagnosticoResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Sin contexto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<DiagnosticoResponse> listar() {
		return service.visibles(apiActor.current()).stream().map(DiagnosticoResponse::from).toList();
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "agregarDiagnostico", summary = "Agregar un diagnostico del centro",
			description = """
					201 si se creo. Si ya existe con el mismo nombre (sin importar mayusculas, tildes \
					ni espacios), 200 con la existente. Exige hc:write.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Diagnostico creado",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DiagnosticoResponse.class))),
			@ApiResponse(responseCode = "200", description = "Ya existia",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DiagnosticoResponse.class))),
			@ApiResponse(responseCode = "400", description = "Nombre vacio o largo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin contexto o sin hc:write",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<DiagnosticoResponse> agregar(@Valid @RequestBody AltaDeDiagnosticoRequest request) {
		DiagnosticoService.Alta alta = service.agregar(apiActor.current(), request.nombre());
		return ResponseEntity.status(alta.creada() ? HttpStatus.CREATED : HttpStatus.OK)
				.body(DiagnosticoResponse.from(alta.diagnostico()));
	}
}
