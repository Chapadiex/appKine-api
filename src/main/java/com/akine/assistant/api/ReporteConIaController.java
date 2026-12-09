package com.akine.assistant.api;

import com.akine.assistant.api.dto.PedidoDeReporteInterpretadoResponse;
import com.akine.assistant.api.dto.PedidoDeReporteRequest;
import com.akine.assistant.application.ReporteConIa;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "Generar reporte con IA": el pedido escrito se convierte en los filtros de la pantalla de Reportes. */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/asistente/reportes",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Asistente", description = "Preguntas en lenguaje natural sobre los datos de la sede")
public class ReporteConIaController {

	private final ReporteConIa reporteConIa;
	private final AsistenteApiActor apiActor;

	public ReporteConIaController(ReporteConIa reporteConIa, AsistenteApiActor apiActor) {
		this.reporteConIa = reporteConIa;
		this.apiActor = apiActor;
	}

	@PostMapping(path = "/interpretar", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "interpretarPedidoDeReporte", summary = "Elegir un reporte con palabras",
			description = """
					Convierte un pedido escrito ("turnos de los últimos 5 días", "lo cobrado este año") en \
					el reporte y el período de la pantalla de Reportes. **No genera el reporte**: el \
					cliente lo pide después con `generarReporte`, que aplica los permisos de siempre. El \
					modelo de lenguaje solo elige filtros; nunca ve ni calcula un número.

					Requiere `asistente:use`, el interruptor `akine.asistente.enabled` y la IA del centro. \
					El texto viaja al proveedor del modelo; la auditoría no lo guarda. Si el pedido no \
					corresponde a ningún reporte, responde 200 sin `reporte` y `entendido` dice por qué.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Los filtros, o por qué no se entendió"),
			@ApiResponse(responseCode = "400", description = "`validation-error`: pedido vacío o de más de 300 "
					+ "caracteres",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `asistente:use` o sin contexto de trabajo activo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "`not-found`: la sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "`asistente-deshabilitado`: el interruptor o la IA del "
					+ "centro están apagados",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "503", description = "`asistente-no-disponible`: el modelo no responde; "
					+ "`asistente-sin-servicio`: el centro no tiene IA o su credencial no sirve; `ia-cupo-agotado`: "
					+ "llegó al cupo del mes",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public PedidoDeReporteInterpretadoResponse interpretarPedidoDeReporte(
			@PathVariable long consultorioId,
			@RequestBody @Valid PedidoDeReporteRequest request) {
		return PedidoDeReporteInterpretadoResponse.de(
				reporteConIa.interpretar(apiActor.current(), consultorioId, request.texto().strip()));
	}
}
