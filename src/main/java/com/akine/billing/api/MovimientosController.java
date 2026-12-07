package com.akine.billing.api;

import com.akine.billing.api.dto.MovimientosDtos.MovimientoDelPeriodoResponse;
import com.akine.billing.api.dto.MovimientosDtos.ResumenResponse;
import com.akine.billing.application.MovimientosDelPeriodo;
import com.akine.billing.domain.OrigenMovimiento;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Todo lo que entro y salio de la sede en un periodo (pantalla Movimientos). Lee el ledger de caja:
 * cobros, reintegros, pagos de obras sociales, pagos de egresos, manuales y reversiones. Registrar
 * se hace por la operacion de cada origen; este recurso solo lista y totaliza.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/movimientos",
		produces = {MediaType.APPLICATION_JSON_VALUE, "application/problem+json"})
@Tag(name = "Caja", description = "Jornadas de caja y movimientos monetarios reales (M20)")
public class MovimientosController {

	private final MovimientosDelPeriodo movimientos;
	private final BillingApiActor apiActor;

	public MovimientosController(MovimientosDelPeriodo movimientos, BillingApiActor apiActor) {
		this.movimientos = movimientos;
		this.apiActor = apiActor;
	}

	@GetMapping
	@Operation(
			operationId = "listarMovimientosDelPeriodo",
			summary = "Movimientos de la sede en un periodo",
			description = "Por fecha de negocio de la sede, mas reciente primero. Cada fila trae su "
					+ "contraparte (paciente, obra social o egreso). Exige `caja:operate`.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Movimientos"),
			@ApiResponse(
					responseCode = "400",
					description = "`desde` posterior a `hasta`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<MovimientoDelPeriodoResponse>> listar(
			@PathVariable long consultorioId,
			@Parameter(description = "Inclusive. Sin valor, no acota por abajo.")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
			@Parameter(description = "Inclusive. Sin valor, no acota por arriba.")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
			@Parameter(schema = @Schema(allowableValues = {
					"INGRESO", "EGRESO", "REVERSION_DE_INGRESO", "REVERSION_DE_EGRESO"}))
			@RequestParam(required = false) String tipo,
			@Parameter(description = "Repetible. Sin valor, todos los origenes.")
			@RequestParam(required = false) Set<OrigenMovimiento> origen,
			@RequestParam(defaultValue = "50") int limite,
			@RequestParam(defaultValue = "0") int desplazamiento) {

		return ResponseEntity.ok(
				movimientos.listar(
								apiActor.current(), consultorioId, desde, hasta, tipo, origen,
								limite, desplazamiento)
						.stream()
						.map(MovimientoDelPeriodoResponse::de)
						.toList());
	}

	@GetMapping("/resumen")
	@Operation(
			operationId = "resumenDeMovimientos",
			summary = "Totales de ingresos y egresos de un periodo",
			description = "Netos de reversiones, en total y por medio de pago. Exige `caja:operate`.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Resumen"),
			@ApiResponse(
					responseCode = "400",
					description = "Falta `desde` o `hasta`, o `desde` es posterior a `hasta`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ResumenResponse> resumen(
			@PathVariable long consultorioId,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {

		return ResponseEntity.ok(ResumenResponse.de(
				movimientos.resumen(apiActor.current(), consultorioId, desde, hasta)));
	}
}
