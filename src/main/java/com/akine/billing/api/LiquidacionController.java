package com.akine.billing.api;

import com.akine.billing.api.dto.LiquidacionDtos.AjusteResponse;
import com.akine.billing.api.dto.LiquidacionDtos.DarDeBajaSaldoRequest;
import com.akine.billing.api.dto.LiquidacionDtos.EstadoDeCuentaResponse;
import com.akine.billing.api.dto.LiquidacionDtos.IngresoResponse;
import com.akine.billing.api.dto.LiquidacionDtos.RegistrarAjusteRequest;
import com.akine.billing.api.dto.LiquidacionDtos.RegistrarIngresoRequest;
import com.akine.billing.api.dto.LiquidacionDtos.ResumenDeFinanciadorResponse;
import com.akine.billing.api.dto.LiquidacionDtos.SaldoDadoDeBajaResponse;
import com.akine.billing.application.LiquidacionService;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lo que pasa despues de presentar una liquidacion (RQ-LIQ-01 a 07, V59): el ingreso repartido entre
 * liquidaciones, las retenciones, la baja de un saldo y el estado de cuenta de la obra social.
 *
 * <p>Controller aparte de {@link PresentacionController}: aquel arma y presenta; este cobra y concilia.
 * Todo exige {@code cobro:register} en la sede, como el resto de M21.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}",
		produces = {MediaType.APPLICATION_JSON_VALUE, "application/problem+json"})
@Tag(name = "Liquidaciones", description = "Ingreso de pagos de financiadores, diferencias y estado de cuenta (M21)")
public class LiquidacionController {

	private final LiquidacionService liquidaciones;
	private final BillingApiActor apiActor;

	public LiquidacionController(LiquidacionService liquidaciones, BillingApiActor apiActor) {
		this.liquidaciones = liquidaciones;
		this.apiActor = apiActor;
	}

	@PostMapping("/financiadores/{financiadorId}/ingresos")
	@Operation(
			operationId = "registrarIngresoDeFinanciador",
			summary = "Registrar un ingreso de la obra social repartido entre liquidaciones",
			description = """
					Una transferencia suele pagar mas de una liquidacion. Este pedido la reparte: cada parte queda \
					como un pago contra su liquidacion, con su movimiento de caja, y todas comparten `ingresoId`.

					**Todo o nada:** si una parte supera el saldo de su liquidacion, no se registra ninguna. \
					**Lo imputado tiene que sumar lo ingresado:** no hay plata que entre sin decir que paga.

					Las liquidaciones tienen que ser de esa obra social y de esta sede. El pago se imputa a la \
					liquidacion, no a sus renglones: al cerrarla, cada sesion queda paga por lo presentado menos \
					su debito.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Ingreso registrado"),
			@ApiResponse(responseCode = "400", description = "Sin imputaciones, una liquidacion repetida, o lo "
					+ "imputado no suma lo ingresado",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El financiador o una liquidacion no existen en la sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "`presentacion-saldo-insuficiente`, "
					+ "`presentacion-estado-invalido`, `caja-no-abierta` o `idempotency-key-conflict`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IngresoResponse> registrarIngreso(
			@PathVariable long consultorioId,
			@PathVariable long financiadorId,
			@RequestBody @Valid RegistrarIngresoRequest request) {

		return ResponseEntity.status(HttpStatus.CREATED).body(IngresoResponse.de(liquidaciones.ingresar(
				apiActor.current(), consultorioId, financiadorId, request.comoComando())));
	}

	@GetMapping("/financiadores/estados-de-cuenta")
	@Operation(
			operationId = "listarEstadosDeCuentaDeFinanciadores",
			summary = "Que obra social esta al dia y cual debe",
			description = """
					Una fila por obra social con liquidaciones presentadas o con prestaciones sin presentar: \
					presentado, debitado, retenido, cobrado, saldo y lo que falta presentar. Las que deben \
					primero, de mayor a menor saldo; saldo cero es al dia. El detalle de cada una es \
					`verEstadoDeCuentaDeFinanciador`.

					**De toda la organizacion**, igual que el estado de cuenta. La sede de la ruta solo decide \
					el acceso.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Las obras sociales, las que deben primero"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<ResumenDeFinanciadorResponse>> estadosDeCuenta(@PathVariable long consultorioId) {
		return ResponseEntity.ok(liquidaciones.resumenDeFinanciadores(apiActor.current(), consultorioId).stream()
				.map(ResumenDeFinanciadorResponse::de)
				.toList());
	}

	@GetMapping("/financiadores/{financiadorId}/estado-de-cuenta")
	@Operation(
			operationId = "verEstadoDeCuentaDeFinanciador",
			summary = "Cuanto debe una obra social y desde cuando",
			description = """
					Totales, lo atendido que falta presentar, las liquidaciones presentadas con saldo —de la mas \
					vieja a la mas nueva, con los dias desde que se presentaron—, el saldo por tramo de antiguedad \
					y los ultimos pagos.

					**De toda la organizacion**, igual que la cuenta corriente: la relacion con la obra social no \
					es de una sede. La sede de la ruta solo decide el acceso.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El estado de cuenta"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El financiador no existe",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<EstadoDeCuentaResponse> estadoDeCuenta(
			@PathVariable long consultorioId, @PathVariable long financiadorId) {

		return ResponseEntity.ok(EstadoDeCuentaResponse.de(
				liquidaciones.estadoDeCuenta(apiActor.current(), consultorioId, financiadorId)));
	}

	@PostMapping("/presentaciones/{presentacionId}/ajustes")
	@Operation(
			operationId = "registrarAjusteDePresentacion",
			summary = "Registrar una retencion o un descuento de la obra social",
			description = """
					Para cuando la obra social paga menos **sin desconocer ninguna prestacion**: retiene impuestos \
					o descuenta gastos. Baja el saldo de la liquidacion y no libera ningun renglon: esa plata no \
					se vuelve a presentar.

					Si lo que pasa es que no reconoce una prestacion, es un **debito** sobre el renglon. Solo \
					sobre una liquidacion presentada; no se edita ni se borra.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Ajuste registrado"),
			@ApiResponse(responseCode = "400", description = "Tipo, importe o motivo invalidos",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La liquidacion no existe",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "`presentacion-saldo-insuficiente` o "
					+ "`presentacion-estado-invalido`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<AjusteResponse> registrarAjuste(
			@PathVariable long consultorioId,
			@PathVariable long presentacionId,
			@RequestBody @Valid RegistrarAjusteRequest request) {

		return ResponseEntity.status(HttpStatus.CREATED).body(AjusteResponse.de(liquidaciones.registrarAjuste(
				apiActor.current(), consultorioId, presentacionId, request.tipo(), request.importe(),
				request.motivo())));
	}

	@GetMapping("/presentaciones/{presentacionId}/ajustes")
	@Operation(
			operationId = "ajustesDePresentacion",
			summary = "Las retenciones y descuentos de una liquidacion")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Del mas viejo al mas nuevo"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La liquidacion no existe",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<AjusteResponse>> ajustes(
			@PathVariable long consultorioId, @PathVariable long presentacionId) {

		return ResponseEntity.ok(liquidaciones.ajustesDe(apiActor.current(), consultorioId, presentacionId)
				.stream().map(AjusteResponse::de).toList());
	}

	@PostMapping("/obligaciones/{obligacionId}/baja-de-saldo")
	@Operation(
			operationId = "darDeBajaSaldoDeObligacion",
			summary = "Dar de baja lo que queda de una deuda del financiador",
			description = """
					La otra salida del resto de un debito parcial: en vez de presentarlo de nuevo, se resigna con \
					motivo. La deuda queda saldada y se guarda cuanto se dio de baja, por que y quien.

					Solo para una deuda **de un financiador, cobrada en parte y que no este en una liquidacion \
					viva**. Una deuda sin ningun cobro se anula con `anularObligacion`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El importe dado de baja"),
			@ApiResponse(responseCode = "400", description = "Sin motivo o sin version",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La deuda no existe en la sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "`obligacion-ya-presentada`, `conflict` (no es una "
					+ "deuda de financiador cobrada en parte) o `concurrent-modification`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<SaldoDadoDeBajaResponse> darDeBajaElSaldo(
			@PathVariable long consultorioId,
			@PathVariable long obligacionId,
			@RequestBody @Valid DarDeBajaSaldoRequest request) {

		return ResponseEntity.ok(new SaldoDadoDeBajaResponse(obligacionId, liquidaciones.darDeBajaElSaldo(
				apiActor.current(), consultorioId, obligacionId, request.motivo(), request.expectedVersion())));
	}
}
