package com.akine.person.api;

import com.akine.person.api.dto.DocumentoDePrestacionResponse;
import com.akine.person.api.dto.QuitarDocumentoDePrestacionRequest;
import com.akine.person.application.ContenidoDeAdjunto;
import com.akine.person.application.DocumentoDePrestacionCommand;
import com.akine.person.application.DocumentoDePrestacionService;
import com.akine.person.application.DocumentoDePrestacionService.DocumentoAlta;
import com.akine.person.domain.TipoDocumentoDePrestacion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * El documento oficial de una prestacion (RQ-REC-09..13).
 *
 * <p>Cuelga de la persona, como los adjuntos, porque el archivo <b>es</b> un adjunto suyo. Lo que
 * cambia es quien puede: ademas de quien gestiona el padron, la recepcion ({@code turno:manage})
 * y el profesional que atiende ({@code sesion:register}).
 */
@RestController
@RequestMapping(path = "/api/v1/personas/{personaId}/documentos-de-prestacion")
@Tag(name = "Documentos de prestacion",
		description = "Orden, autorizacion, bono o planilla de la obra social, adjuntos al turno "
				+ "o a la sesion")
public class DocumentoDePrestacionController {

	private final DocumentoDePrestacionService servicio;
	private final PersonApiActor apiActor;

	public DocumentoDePrestacionController(
			DocumentoDePrestacionService servicio, PersonApiActor apiActor) {
		this.servicio = servicio;
		this.apiActor = apiActor;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "adjuntarDocumentoDePrestacion",
			summary = "Adjuntar el documento de una prestacion",
			description = """
					RQ-REC-09. Sube el archivo y lo deja adjunto al turno, a la sesion, a la orden \
					o a la autorizacion, en un paso. Al menos uno de los cuatro tiene que venir.

					EL ARCHIVO SE GUARDA UNA SOLA VEZ, como adjunto del paciente: tambien aparece \
					entre sus documentos. Se aceptan PDF, PNG y JPEG, decididos por los bytes.

					Si viene ordenId o autorizacionId y esa orden o autorizacion todavia no tenia \
					documento, queda enlazada a este.

					ES IDEMPOTENTE: el mismo archivo para el mismo turno y sesion devuelve 200 con \
					el documento que ya estaba.

					Lo puede hacer quien tiene paciente:manage, turno:manage o sesion:register en \
					la sede del contexto.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Documento adjuntado",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DocumentoDePrestacionResponse.class))),
			@ApiResponse(responseCode = "200",
					description = "Ese archivo ya estaba adjunto a esa prestacion",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DocumentoDePrestacionResponse.class))),
			@ApiResponse(responseCode = "400",
					description = "Tipo de archivo no permitido, archivo demasiado grande, o "
							+ "falta a que se adjunta",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo activo, o sin ninguno de los tres "
							+ "permisos",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La persona, la orden o la autorizacion no existen, o son de "
							+ "otra organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La persona esta dada de baja",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	@SuppressWarnings("checkstyle:ParameterNumber")
	public ResponseEntity<DocumentoDePrestacionResponse> adjuntar(

			@Parameter(description = "Paciente de la prestacion", example = "42")
			@PathVariable long personaId,

			@Parameter(description = "El archivo. PDF, PNG o JPEG")
			@RequestPart("archivo") MultipartFile archivo,

			@Parameter(description = "Que papel es")
			@RequestParam TipoDocumentoDePrestacion tipo,

			@Parameter(description = "Titulo con el que describirlo. Opcional")
			@RequestParam(required = false) String titulo,

			@Parameter(description = "Turno al que se adjunta", example = "880")
			@RequestParam(required = false) Long turnoId,

			@Parameter(description = "Sesion a la que se adjunta", example = "77")
			@RequestParam(required = false) Long sesionId,

			@Parameter(description = "Orden medica que respalda", example = "12")
			@RequestParam(required = false) Long ordenId,

			@Parameter(description = "Autorizacion que respalda", example = "9")
			@RequestParam(required = false) Long autorizacionId) {

		DocumentoAlta resultado = servicio.adjuntar(
				apiActor.current(),
				personaId,
				new DocumentoDePrestacionCommand(
						tipo,
						titulo,
						AdjuntoController.nombreDe(archivo),
						archivo.getContentType(),
						AdjuntoController.bytesDe(archivo),
						turnoId,
						sesionId,
						ordenId,
						autorizacionId));

		DocumentoDePrestacionResponse cuerpo =
				DocumentoDePrestacionResponse.from(resultado.documento());
		if (!resultado.creado()) {
			return ResponseEntity.ok(cuerpo);
		}
		return ResponseEntity
				.created(URI.create("/api/v1/personas/" + personaId
						+ "/documentos-de-prestacion/" + cuerpo.id()))
				.body(cuerpo);
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "listarDocumentosDePrestacion",
			summary = "Listar los documentos de una prestacion",
			description = """
					RQ-REC-10. Los documentos vigentes del paciente adjuntos a ese turno O a esa \
					sesion. Sin ninguno de los dos filtros, todos los del paciente. Devuelve la \
					metadata, nunca el contenido.

					Lo puede ver quien tiene paciente:read, turno:read o sesion:register en la \
					sede del contexto.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Documentos, mas nuevos primero",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(
									implementation = DocumentoDePrestacionResponse.class)))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo activo, o sin ninguno de los tres "
							+ "permisos",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La persona no existe, o es de otra organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public List<DocumentoDePrestacionResponse> listar(

			@Parameter(description = "Paciente de la prestacion", example = "42")
			@PathVariable long personaId,

			@Parameter(description = "Solo los de este turno", example = "880")
			@RequestParam(required = false) Long turnoId,

			@Parameter(description = "Solo los de esta sesion", example = "77")
			@RequestParam(required = false) Long sesionId) {

		return servicio.listar(apiActor.current(), personaId, turnoId, sesionId)
				.stream()
				.map(DocumentoDePrestacionResponse::from)
				.toList();
	}

	@GetMapping(path = "/{documentoId}/contenido",
			produces = {MediaType.APPLICATION_OCTET_STREAM_VALUE,
					MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(
			operationId = "descargarDocumentoDePrestacion",
			summary = "Descargar el documento de una prestacion",
			description = """
					Entrega los bytes del adjunto, con el tipo detectado al subir y el nombre \
					original en Content-Disposition. Es el mismo archivo que se descarga desde \
					los adjuntos del paciente; aca alcanza con paciente:read, turno:read o \
					sesion:register.

					Cada descarga se audita.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El contenido del archivo",
					content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE)),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo activo, o sin ninguno de los tres "
							+ "permisos",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La persona o el documento no existen, son de otra "
							+ "organizacion, o el documento ya se quito de la prestacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "El almacenamiento no tiene el contenido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<byte[]> descargar(
			@PathVariable long personaId, @PathVariable long documentoId) {

		ContenidoDeAdjunto contenido =
				servicio.contenido(apiActor.current(), personaId, documentoId);

		// attachment y nosniff, igual que la descarga de adjuntos: ver AdjuntoController.
		ContentDisposition disposicion = ContentDisposition.attachment()
				.filename(contenido.nombreArchivo(), StandardCharsets.UTF_8)
				.build();

		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, disposicion.toString())
				.header("X-Content-Type-Options", "nosniff")
				.contentType(MediaType.parseMediaType(contenido.contentType()))
				.body(contenido.contenido());
	}

	@DeleteMapping(path = "/{documentoId}", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "quitarDocumentoDePrestacion",
			summary = "Quitar el documento de una prestacion",
			description = """
					Quita el VINCULO, con motivo obligatorio. El archivo sigue entre los \
					documentos del paciente y se da de baja, si corresponde, desde ahi.

					Un documento ya quitado responde 409.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Documento quitado de la prestacion",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = DocumentoDePrestacionResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta el motivo",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403",
					description = "Sin contexto de trabajo activo, o sin ninguno de los tres "
							+ "permisos",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404",
					description = "La persona o el documento no existen, o son de otra "
							+ "organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409",
					description = "El documento ya estaba quitado, o la version no coincide",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public DocumentoDePrestacionResponse quitar(
			@PathVariable long personaId,
			@PathVariable long documentoId,
			@Valid @RequestBody QuitarDocumentoDePrestacionRequest request) {

		return DocumentoDePrestacionResponse.from(servicio.darDeBaja(
				apiActor.current(), personaId, documentoId,
				request.motivo(), request.expectedVersion()));
	}
}
