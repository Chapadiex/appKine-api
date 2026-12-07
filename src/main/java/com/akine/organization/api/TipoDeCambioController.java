package com.akine.organization.api;

import com.akine.organization.api.dto.ActualizacionDeTipoDeCambioResponse;
import com.akine.organization.api.dto.CargarTipoDeCambioRequest;
import com.akine.organization.api.dto.TipoDeCambioDePlataformaResponse;
import com.akine.organization.api.dto.TipoDeCambioResponse;
import com.akine.organization.application.ActualizadorDeTipoDeCambio;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.TipoDeCambioService;
import com.akine.platform.spi.tenant.TenantContextHolder;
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
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Tipo de cambio que carga la plataforma para cobrar en pesos los precios en dolares (28/11/2026,
 * docs/diseno/AKINE-pago-mercadopago.md §16). Como el resto de {@code /platform/**}, responde 403 y
 * no 404 a quien no es de plataforma.
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class TipoDeCambioController {

	private final TipoDeCambioService tiposDeCambio;
	private final ActualizadorDeTipoDeCambio actualizador;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public TipoDeCambioController(TipoDeCambioService tiposDeCambio, ActualizadorDeTipoDeCambio actualizador,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.tiposDeCambio = tiposDeCambio;
		this.actualizador = actualizador;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = "/api/v1/platform/tipo-de-cambio", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getTipoDeCambioDePlataforma",
			summary = "Tipo de cambio vigente",
			description = "El tipo de cambio con que hoy se cobran en pesos los precios en dolares; vigente nulo si "
					+ "todavia no se cargo ninguno. Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Tipo de cambio vigente, o nulo",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = TipoDeCambioDePlataformaResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TipoDeCambioDePlataformaResponse> vigente() {
		exigirPlataforma();
		return ResponseEntity.ok(new TipoDeCambioDePlataformaResponse(
				tiposDeCambio.vigente(Instant.now()).map(TipoDeCambioResponse::from).orElse(null)));
	}

	@PostMapping(path = "/api/v1/platform/tipo-de-cambio", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "cargarTipoDeCambio",
			summary = "Cargar un tipo de cambio",
			description = """
					Inserta un tipo de cambio (pesos por dolar) desde vigenteDesde, ahora si no se manda. \
					Nunca edita ni borra lo anterior: lo vigente es el de mayor vigenteDesde que ya llego. \
					No puede ser retroactivo ni repetir la vigencia de otro. Un intento de pago ya creado \
					conserva el tipo de cambio con que se cotizo. Queda auditado. Reservado a la \
					administracion de plataforma.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Tipo de cambio cargado",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = TipoDeCambioResponse.class))),
			@ApiResponse(responseCode = "400", description = "Valor fuera de rango, vigencia retroactiva o repetida",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TipoDeCambioResponse> cargar(@Valid @RequestBody CargarTipoDeCambioRequest request) {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.status(HttpStatus.CREATED).body(TipoDeCambioResponse.from(
				tiposDeCambio.cargar(request.arsPorUsd(), request.vigenteDesde(), actor.accountId())));
	}

	@PostMapping(path = "/api/v1/platform/tipo-de-cambio/desde-internet",
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "traerTipoDeCambioDeInternet",
			summary = "Traer el tipo de cambio de internet",
			description = """
					Consulta el dolar oficial del Banco Nacion, precio de venta (dolarapi.com), y si es \
					distinto del vigente lo carga desde ahora con origen AUTOMATICO. Si es igual no carga \
					nada y responde actualizado falso. El backend hace lo mismo solo cada pocas horas. \
					503 tipo-de-cambio-no-disponible si la fuente no responde o la consulta esta apagada: \
					se puede cargar a mano. Queda auditado. Reservado a la administracion de plataforma.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Consulta hecha, con o sin tipo de cambio nuevo",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ActualizacionDeTipoDeCambioResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "503",
					description = "La fuente no respondio o la consulta esta apagada (tipo-de-cambio-no-disponible). "
							+ "Retry-After dice en cuantos segundos reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ActualizacionDeTipoDeCambioResponse> traerDeInternet() {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.ok(ActualizacionDeTipoDeCambioResponse.from(actualizador.actualizar(actor.accountId())));
	}

	@GetMapping(path = "/api/v1/platform/tipo-de-cambio/historial", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getHistorialDeTipoDeCambio",
			summary = "Historial de tipos de cambio",
			description = "Todos los tipos de cambio cargados, el de vigenteDesde mas nuevo primero. Reservado a "
					+ "la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Tipos de cambio, el mas nuevo primero. Vacio si no hay",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(schema = @Schema(implementation = TipoDeCambioResponse.class)))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<TipoDeCambioResponse>> historial() {
		exigirPlataforma();
		return ResponseEntity.ok(tiposDeCambio.historial().stream().map(TipoDeCambioResponse::from).toList());
	}

	private ApiActor exigirPlataforma() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return actor;
	}
}
