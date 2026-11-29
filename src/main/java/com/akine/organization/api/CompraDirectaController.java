package com.akine.organization.api;

import com.akine.organization.api.dto.CompraDirectaRequest;
import com.akine.organization.api.dto.CompraIniciadaResponse;
import com.akine.organization.api.dto.EstadoDeCompraResponse;
import com.akine.organization.application.CompraDirectaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Compra directa de un centro desde la landing (28/11/2026, tramo B, docs/diseno/AKINE-compra-directa.md
 * §4): publica, sin sesion y fuera del contexto de tenant. El centro se crea cuando Mercado Pago
 * aprueba el pago.
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class CompraDirectaController {

	static final String BASE = "/api/v1/public/compras";

	private final CompraDirectaService service;
	private final Validator validator;

	public CompraDirectaController(CompraDirectaService service, Validator validator) {
		this.service = service;
		this.validator = validator;
	}

	@PostMapping(path = BASE, consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
	@Operation(
			operationId = "comprarCentro",
			summary = "Comprar un centro desde la landing",
			description = """
					Publico, sin sesion, limitado por IP. Cotiza en el servidor el plan, los servicios, la IA y \
					los meses (el cliente no manda montos), guarda la compra con el total congelado y crea la \
					preferencia de Checkout Pro, que vuelve a /compra/resultado?ref=<referencia> del frontend. \
					Pago en una sola cuota. El centro se crea, activo y sin prueba, cuando Mercado Pago aprueba \
					el pago, y el comprador recibe una invitacion para fijar su contrasena. Idempotente por \
					Idempotency-Key sobre el pedido entero: la misma clave con otro pedido es 409. Si llega el \
					campo trampa (sitioWeb) responde igual, antes de validar el cuerpo o Idempotency-Key, y no \
					guarda nada. Con el pago en linea apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Compra creada; redirigir a initPoint",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = CompraIniciadaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta un dato, un dato invalido, ningun servicio, "
					+ "zona horaria invalida, falta Idempotency-Key, o no se aceptaron los terminos vigentes "
					+ "(errors.aceptaTerminos o errors.versionTerminos)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "Pago en linea apagado, o el plan no existe o no se ofrece",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Falta un precio o el tipo de cambio (precio-no-definido), "
					+ "o la clave se uso con otro pedido (idempotency-key-conflict)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "429", description = "Demasiados pedidos desde esta direccion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "502", description = "Mercado Pago no respondio (pago-no-disponible)",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<CompraIniciadaResponse> comprar(
			@Parameter(description = "Clave de idempotencia de la compra, hasta 100 caracteres. Obligatoria: "
					+ "sin ella responde 400")
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			@RequestBody CompraDirectaRequest request) throws MethodArgumentNotValidException {
		// El campo trampa antes que cualquier validacion (§9.9): un bot que manda datos invalidos o
		// sin clave recibe el mismo exito falso y no aprende nada de un 400. Por eso ni @Valid ni el
		// header obligatorio: los dos responderian antes de llegar aca.
		if (CompraDirectaService.esTrampa(request.sitioWeb())) {
			return ResponseEntity.status(HttpStatus.CREATED).body(CompraIniciadaResponse.from(service.trampa()));
		}
		validar(request);
		CompraDirectaService.CompraIniciada compra = service.crear(new CompraDirectaService.Pedido(
				request.planCode(), sinRepetir(request.servicios(), "servicio"),
				sinRepetir(request.adicionales(), "adicional"), request.meses(), request.nombre(),
				request.apellido(), request.email(), request.telefono(), request.nombreCentro(), request.ciudad(),
				request.zonaHoraria(), request.aceptaTerminos(), request.versionTerminos(), request.sitioWeb()),
				idempotencyKey);
		return ResponseEntity.status(HttpStatus.CREATED).body(CompraIniciadaResponse.from(compra));
	}

	@GetMapping(path = BASE + "/{referencia}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "verCompraDeCentro",
			summary = "Estado de una compra desde la landing",
			description = """
					Publico, sin sesion. Solo el estado y el correo enmascarado: nunca otros datos del \
					comprador. Si el pago todavia no se conoce, lo consulta a Mercado Pago por la referencia y \
					lo procesa por el mismo camino que la notificacion; si el centro lleva mas de 2 minutos \
					creandose, relanza el alta. Una referencia que no existe responde VENCIDA. La pagina de \
					resultado la consulta cada pocos segundos; nunca lee el status de la URL. Con el pago en \
					linea apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Estado de la compra",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = EstadoDeCompraResponse.class))),
			@ApiResponse(responseCode = "404", description = "Pago en linea apagado",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "429", description = "Demasiadas consultas desde esta direccion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<EstadoDeCompraResponse> ver(
			@Parameter(description = "Referencia publica de la compra") @PathVariable UUID referencia) {
		return ResponseEntity.ok(EstadoDeCompraResponse.from(service.ver(referencia)));
	}

	/**
	 * Lo que haria {@code @Valid}, con la misma respuesta: un {@link MethodArgumentNotValidException}
	 * que {@code GlobalExceptionHandler} traduce al 400 de siempre, con {@code errors} por campo.
	 */
	private void validar(CompraDirectaRequest request) throws MethodArgumentNotValidException {
		Set<ConstraintViolation<CompraDirectaRequest>> violaciones = validator.validate(request);
		if (violaciones.isEmpty()) {
			return;
		}
		BeanPropertyBindingResult errores = new BeanPropertyBindingResult(request, "compraDirectaRequest");
		violaciones.forEach(v -> errores.addError(new FieldError("compraDirectaRequest",
				v.getPropertyPath().toString(), v.getInvalidValue(), false, null, null, v.getMessage())));
		try {
			MethodParameter parametro = new MethodParameter(CompraDirectaController.class.getMethod("comprar",
					String.class, CompraDirectaRequest.class), 1);
			throw new MethodArgumentNotValidException(parametro, errores);
		} catch (NoSuchMethodException imposible) {
			throw new IllegalStateException(imposible);
		}
	}

	/** Las listas del contrato, como conjunto: un elemento repetido es 400 (el pedido no es ambiguo). */
	private static <T> Set<T> sinRepetir(List<T> lista, String que) {
		if (lista == null || lista.isEmpty()) {
			return Set.of();
		}
		if (lista.contains(null)) {
			throw new IllegalArgumentException("Hay un " + que + " vacio");
		}
		Set<T> conjunto = Set.copyOf(lista);
		if (conjunto.size() != lista.size()) {
			throw new IllegalArgumentException("Hay un " + que + " repetido");
		}
		return conjunto;
	}
}
