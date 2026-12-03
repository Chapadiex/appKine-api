package com.akine.contracting.api;

import com.akine.contracting.api.dto.CoberturaFinanciadorResponse;
import com.akine.contracting.api.dto.CoberturaPracticaResponse;
import com.akine.contracting.api.dto.DefinirArancelDePracticaRequest;
import com.akine.contracting.api.dto.ReglaCoberturaRequest;
import com.akine.contracting.api.dto.ReglaCoberturaResponse;
import com.akine.contracting.api.dto.SimulacionDeReglaResponse;
import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.application.CoberturasService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

/**
 * La pantalla Coberturas (V65): arancel por practica, reglas de cobertura y el coseguro que resulta.
 *
 * <p>Coseguro = arancel − lo que paga la obra social. El cliente no calcula: todo importe viene de
 * aca, y sale de la misma regla que usa el registro de la prestacion
 * ({@code contracting.spi.ResolutorDeCobertura}).
 *
 * <p>Aranceles y reglas son de la organizacion, iguales en todas las sedes; una regla puede acotarse
 * a una sede. Leer exige {@code convenio:read}; escribir, {@code convenio:manage}.
 */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(
		name = "Coberturas",
		description = "Arancel por practica, reglas de cobertura de obras sociales y coseguro")
public class CoberturaController {

	private static final String SIN_LECTURA =
			"Sin contexto de trabajo activo o sin convenio:read (el rol PACIENTE no lo tiene)";
	private static final String SIN_GESTION = "Sin contexto de trabajo activo o sin convenio:manage";

	private final CoberturasService coberturas;
	private final ContractingApiActor apiActor;

	public CoberturaController(CoberturasService coberturas, ContractingApiActor apiActor) {
		this.coberturas = coberturas;
		this.apiActor = apiActor;
	}

	@GetMapping("/coberturas/financiadores")
	@Operation(
			operationId = "listFinanciadoresDeCoberturas",
			summary = "Listar las obras sociales con sus planes y cuantas reglas tienen",
			description = """
					La columna izquierda de la pantalla Coberturas. Trae los financiadores activos \
					con sus planes activos, para poder buscar por nombre de obra social o de plan. \
					conExcepcion marca los planes que hoy tienen una regla propia vigente.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Obras sociales de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = CoberturaFinanciadorResponse.class)))),
			@ApiResponse(responseCode = "403", description = SIN_LECTURA,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<CoberturaFinanciadorResponse>> financiadores() {
		return ResponseEntity.ok(coberturas.financiadores(apiActor.current()).stream()
				.map(CoberturaFinanciadorResponse::de)
				.toList());
	}

	@GetMapping("/coberturas/practicas")
	@Operation(
			operationId = "resolverCoberturaDePracticas",
			summary = "Cuanto paga la obra social y el coseguro de cada practica",
			description = """
					Una fila por practica con arancel cargado, ya resuelta para la obra social, el \
					plan y la sede pedidos. Sin financiadorId es la atencion PARTICULAR: la obra \
					social paga cero y el coseguro es el arancel.

					COMO SE ELIGE LA REGLA: entre las reglas VIGENTES a la fecha que coinciden (un \
					campo vacio en la regla coincide con todo), si alguna es NO_CUBRE gana la \
					exclusion; si no, gana la mas especifica (plan 4 + practica 2 + sede 1). Sin \
					ninguna, origen = SIN_REGLA y se cobra como particular.

					porcentajeFinanciador viaja siempre, aunque la regla sea de monto fijo. \
					Importes con 2 decimales, redondeo half-up.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Practicas con su cobertura",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = CoberturaPracticaResponse.class)))),
			@ApiResponse(responseCode = "400", description = "El plan no es de esa obra social",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = SIN_LECTURA,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La obra social o la sede no existen",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<CoberturaPracticaResponse>> practicas(

			@Parameter(description = "Obra social. Si se omite, particular", example = "31")
			@RequestParam(required = false) Long financiadorId,

			@Parameter(description = "Plan del paciente", example = "88")
			@RequestParam(required = false) Long planId,

			@Parameter(description = "Sede de la atencion", example = "20")
			@RequestParam(required = false) Long consultorioId,

			@Parameter(description = "Dia de la atencion. Si se omite, hoy", example = "2026-11-30")
			@RequestParam(required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {

		return ResponseEntity.ok(coberturas
				.practicas(apiActor.current(), financiadorId, planId, consultorioId, fecha).stream()
				.map(CoberturaPracticaResponse::de)
				.toList());
	}

	@PutMapping(path = "/coberturas/practicas/{practicaId}/arancel",
			consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "definirArancelDePractica",
			summary = "Definir el arancel de una practica",
			description = """
					El arancel es uno por practica para toda la organizacion. Cambiarlo recalcula \
					los coseguros de aca en adelante; lo ya atendido conserva sus valores.

					Desde que tiene arancel la practica aparece en la pantalla. El servicio es \
					opcional (V72): el arancel es de la practica. Una practica que ya tenia \
					servicio y reglas de cobertura propias no se puede cambiar de servicio.

					Responde la practica como particular (sin obra social).""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Arancel definido",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = CoberturaPracticaResponse.class))),
			@ApiResponse(responseCode = "400",
					description = "Arancel negativo o servicio inexistente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = SIN_GESTION,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La practica no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "Version desactualizada (concurrent-modification)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<CoberturaPracticaResponse> definirArancel(

			@Parameter(description = "Identificador de la practica", example = "412")
			@PathVariable long practicaId,

			@Valid @RequestBody DefinirArancelDePracticaRequest request) {

		return ResponseEntity.ok(CoberturaPracticaResponse.de(coberturas.definirArancel(
				apiActor.current(), practicaId, request.servicioId(), request.arancel(),
				request.expectedVersion())));
	}

	@GetMapping("/financiadores/{financiadorId}/reglas-de-cobertura")
	@Operation(
			operationId = "listReglasDeCobertura",
			summary = "Listar las reglas de cobertura de una obra social",
			description = """
					Primero las vigentes hoy, de la mas general a la mas especifica; al final las \
					no vigentes (vencidas o que todavia no empezaron), que no participan del \
					calculo.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Reglas de la obra social",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = ReglaCoberturaResponse.class)))),
			@ApiResponse(responseCode = "403", description = SIN_LECTURA,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La obra social no existe",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<ReglaCoberturaResponse>> reglas(

			@Parameter(description = "Identificador de la obra social", example = "31")
			@PathVariable long financiadorId) {

		return ResponseEntity.ok(coberturas.reglas(apiActor.current(), financiadorId).stream()
				.map(ReglaCoberturaResponse::de)
				.toList());
	}

	@PostMapping(path = "/financiadores/{financiadorId}/reglas-de-cobertura",
			consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "createReglaDeCobertura",
			summary = "Cargar una regla de cobertura",
			description = """
					Dice cuanto paga la obra social. Plan, practica y sede se omiten cuando la \
					regla vale para todos; se cargan solo cuando algo paga distinto.

					TOTAL y NO_CUBRE no llevan valor; PORCENTAJE lleva de 0 a 100; MONTO, un \
					importe mayor o igual a cero (si supera el arancel, la obra social paga hasta \
					el arancel).

					El servicio es opcional (V72): sin servicio, la regla vale para cualquier \
					practica; con servicio, solo para las de ese servicio.

					NO PUEDE HABER DOS REGLAS DE LA MISMA COMBINACION (plan, servicio, practica, \
					sede) CON VIGENCIAS SUPERPUESTAS: 409 regla-cobertura-solapada. Para cambiar \
					una cobertura se cierra la regla vieja con vigenciaHasta y se carga otra.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Regla creada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ReglaCoberturaResponse.class))),
			@ApiResponse(responseCode = "400",
					description = "Plan de otra obra social, practica sin arancel o de otro servicio, "
							+ "valor fuera de rango o vigencia invertida",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = SIN_GESTION,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La obra social o la sede no existen",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "Vigencia superpuesta con otra regla igual (regla-cobertura-solapada)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ReglaCoberturaResponse> crearRegla(

			@Parameter(description = "Identificador de la obra social", example = "31")
			@PathVariable long financiadorId,

			@Valid @RequestBody ReglaCoberturaRequest request) {

		ReglaView creada = coberturas.crearRegla(
				apiActor.current(), financiadorId, request.comoComando());
		return ResponseEntity
				.created(URI.create("/api/v1/financiadores/" + financiadorId
						+ "/reglas-de-cobertura/" + creada.id()))
				.body(ReglaCoberturaResponse.de(creada));
	}

	@PutMapping(path = "/financiadores/{financiadorId}/reglas-de-cobertura/{reglaId}",
			consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "updateReglaDeCobertura",
			summary = "Editar una regla de cobertura",
			description = """
					Reemplaza la regla; expectedVersion es obligatoria. Lo ya atendido no cambia, \
					porque la prestacion guardo su copia. Las mismas validaciones que el alta.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Regla actualizada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ReglaCoberturaResponse.class))),
			@ApiResponse(responseCode = "400",
					description = "Falta expectedVersion, o las validaciones del alta",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = SIN_GESTION,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La obra social, la regla o la sede no existen",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "Vigencia superpuesta (regla-cobertura-solapada) o version "
							+ "desactualizada (concurrent-modification)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ReglaCoberturaResponse> editarRegla(

			@Parameter(description = "Identificador de la obra social", example = "31")
			@PathVariable long financiadorId,

			@Parameter(description = "Identificador de la regla", example = "501")
			@PathVariable long reglaId,

			@Valid @RequestBody ReglaCoberturaRequest request) {

		if (request.expectedVersion() == null) {
			throw new IllegalArgumentException("La version esperada es obligatoria para editar");
		}
		return ResponseEntity.ok(ReglaCoberturaResponse.de(coberturas.editarRegla(
				apiActor.current(), financiadorId, reglaId, request.comoComando(),
				request.expectedVersion())));
	}

	@PostMapping(path = "/financiadores/{financiadorId}/reglas-de-cobertura/simular",
			consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "simularReglaDeCobertura",
			summary = "Vista previa de una regla de cobertura, sin guardarla",
			description = """
					La frase "Así queda" y un ejemplo con arancel, lo que paga la obra social y el \
					coseguro. Si la regla es para todas las practicas, el ejemplo usa la primera \
					con arancel (del servicio, si la regla tiene uno). No guarda nada ni valida superposicion de vigencias.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Vista previa",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = SimulacionDeReglaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Las validaciones del alta",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = SIN_LECTURA,
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La obra social o la sede no existen",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<SimulacionDeReglaResponse> simular(

			@Parameter(description = "Identificador de la obra social", example = "31")
			@PathVariable long financiadorId,

			@Valid @RequestBody ReglaCoberturaRequest request) {

		return ResponseEntity.ok(SimulacionDeReglaResponse.de(
				coberturas.simular(apiActor.current(), financiadorId, request.comoComando())));
	}
}
