package com.akine.organization.api;

import com.akine.organization.api.dto.IntentoDePagoDePlataformaResponse;
import com.akine.organization.api.dto.IntentoDePagoPageResponse;
import com.akine.organization.api.dto.ResolverPagoRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IntentoDePagoDePlataformaView;
import com.akine.organization.application.PagoService;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.ReintentoDeAltaPorCompra;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Bandeja de pagos con Mercado Pago de la plataforma (27/11/2026, spec §6.3 y §8): lo que quedo
 * A_REVISAR se resuelve a mano, registrando el cobro o cerrandolo sin cobro.
 */
@RestController
@RequestMapping(path = "/api/v1/platform/pagos", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class PlatformPagoController {

	private final PagoService service;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;
	private final ReintentoDeAltaPorCompra reintento;
	private final AltaPorCompra altaPorCompra;

	public PlatformPagoController(PagoService service, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder, ReintentoDeAltaPorCompra reintento,
			AltaPorCompra altaPorCompra) {
		this.service = service;
		this.reintento = reintento;
		this.altaPorCompra = altaPorCompra;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(operationId = "listarPagosDePlataforma", summary = "Bandeja de pagos de la plataforma",
			description = "Los intentos de pago de todos los centros, los mas nuevos primero, filtrables por "
					+ "estado y por nombre del centro (en una compra directa sin centro, el que se compro). Trae "
					+ "ademas el total a revisar. Con estado A_REVISAR incluye las compras directas que llevan mas "
					+ "de 5 minutos creando el centro (altaTrabada), y el total las cuenta. Reservado a la "
					+ "administracion de plataforma. El tamano de pagina se acota a " + ApiPaging.TAMANO_MAXIMO + ".")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Pagina de pagos",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = IntentoDePagoPageResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IntentoDePagoPageResponse> listar(
			@Parameter(description = "Estado; sin el, todos", example = "A_REVISAR")
			@RequestParam(required = false) EstadoDeIntento estado,
			@Parameter(description = "Texto a buscar en el nombre del centro, la referencia, el motivo de revision, el estado (Aprobado, A revisar...) o el plan (por nombre, codigo, nombre comercial o sigla)", example = "movimiento")
			@RequestParam(required = false) String q,
			@Parameter(description = "Pagina, base cero", example = "0")
			@RequestParam(defaultValue = ApiPaging.PAGINA_POR_DEFECTO) int page,
			@Parameter(description = "Elementos por pagina", example = "10")
			@RequestParam(defaultValue = ApiPaging.TAMANO_POR_DEFECTO) int size) {
		exigirPlataforma();
		Page<IntentoDePagoDePlataformaView> pagina = service.listarParaPlataforma(estado, q,
				PageRequest.of(ApiPaging.pagina(page), ApiPaging.tamano(size)));
		return ResponseEntity.ok(new IntentoDePagoPageResponse(
				pagina.getContent().stream().map(IntentoDePagoDePlataformaResponse::from).toList(),
				pagina.getNumber(), pagina.getSize(), pagina.getTotalElements(), pagina.getTotalPages(),
				service.cantidadARevisar()));
	}

	@PostMapping("/{referencia}/registrar-cobro")
	@Operation(operationId = "registrarCobroDePago", summary = "Registrar el cobro de un pago a revisar",
			description = """
					Registra el cobro con los meses y el total del intento y lo pasa a APROBADO. Si la \
					suscripcion esta SUSPENDIDA o CANCELADA, 409 subscription-suspended: se reactiva primero. \
					Una compra directa (origen COMPRA) no admite esta accion, 409 conflict: se usa Reintentar el alta. \
					Si el intento ya no esta a revisar, o Mercado Pago ya informo el pago devuelto o con contracargo, \
					409 conflict. Reservado a la administracion de plataforma.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Cobro registrado",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = IntentoDePagoDePlataformaResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe el intento",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Suscripcion que no admite cobro, intento ya resuelto o pago devuelto en Mercado Pago",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IntentoDePagoDePlataformaResponse> registrarCobro(
			@Parameter(description = "Referencia publica del intento") @PathVariable UUID referencia) {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.ok(IntentoDePagoDePlataformaResponse.from(
				service.registrarCobroDeIntento(referencia, actor.accountId())));
	}

	@PostMapping(path = "/{referencia}/resolver", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "resolverPagoSinCobro", summary = "Resolver un pago a revisar sin cobro",
			description = "Lo pasa a RECHAZADO con la nota como motivo (obligatoria, hasta 200 caracteres) y "
					+ "queda auditado; una compra directa queda CERRADA y no se reintenta mas (la devolucion se hace "
					+ "en Mercado Pago). Si el intento ya no esta a revisar, 409 conflict. Reservado a la "
					+ "administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Pago resuelto sin cobro",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = IntentoDePagoDePlataformaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta la nota o es demasiado larga",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe el intento",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El intento ya no esta a revisar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IntentoDePagoDePlataformaResponse> resolver(
			@Parameter(description = "Referencia publica del intento") @PathVariable UUID referencia,
			@Valid @RequestBody ResolverPagoRequest request) {
		ApiActor actor = exigirPlataforma();
		return ResponseEntity.ok(IntentoDePagoDePlataformaResponse.from(
				service.resolverSinCobro(referencia, request.nota(), actor.accountId())));
	}

	@PostMapping("/{referencia}/reintentar-alta")
	@Operation(operationId = "reintentarAltaDeCompra", summary = "Reintentar el alta de una compra directa",
			description = """
					Vuelve a correr, en el acto, el alta del centro de una compra directa a revisar o trabada: \
					crea el centro activo, invita al comprador como duenio y acredita el pago. Si ya estaba \
					creado no hace nada. Si vuelve a fallar, queda a revisar con el motivo nuevo (se lee en \
					motivoRevision). Solo se reintenta una compra trabada o a revisar con causaRevision \
					ALTA_FALLIDA. 409 conflict si no es una compra directa, si se cerro sin cobro, si todavia no \
					tiene un pago aprobado o si esta a revisar por otro monto o un segundo pago. Reservado a la \
					administracion de plataforma.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Resultado del alta: estadoCompra LISTA o A_REVISAR",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = IntentoDePagoDePlataformaResponse.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe el intento",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "No es una compra directa, se cerro sin cobro, no tiene pago aprobado o su causa no admite reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<IntentoDePagoDePlataformaResponse> reintentarAlta(
			@Parameter(description = "Referencia publica del intento") @PathVariable UUID referencia) {
		exigirPlataforma();
		altaPorCompra.exigirReintentable(referencia);
		reintento.reintentar(referencia);
		return ResponseEntity.ok(IntentoDePagoDePlataformaResponse.from(service.verParaPlataforma(referencia)));
	}

	private ApiActor exigirPlataforma() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return actor;
	}
}
