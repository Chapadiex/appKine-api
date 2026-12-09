package com.akine.organization.api;

import com.akine.organization.api.dto.MovimientosDePlataformaResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.MovimientosDePlataformaService;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Filtro;
import com.akine.platform.spi.tenant.TenantContextHolder;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Registro de pagos de la plataforma (01/12/2026). Como el resto de /platform, 403 a quien no es de plataforma. */
@RestController
@Tag(name = "Plataforma",
		description = "Administracion de la plataforma: acceso de soporte y roles globales")
public class PlatformMovimientosController {

	private final MovimientosDePlataformaService movimientos;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlatformMovimientosController(MovimientosDePlataformaService movimientos,
			AuthorizationGuard authorizationGuard, TenantContextHolder tenantContextHolder) {
		this.movimientos = movimientos;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = "/api/v1/platform/movimientos", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "listMovimientosDePlataforma",
			summary = "Registro de pagos: cobros y cargos de todos los centros",
			description = "Cobros de la suscripcion (manuales y de Mercado Pago) y cargos de ajuste, del mas "
					+ "nuevo al mas viejo, con los totales del filtro. Los intentos de Mercado Pago sin "
					+ "aprobar siguen en su propio listado. Reservado a la administracion de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Pagina de movimientos",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = MovimientosDePlataformaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Un filtro fuera de vocabulario o una fecha mal formada",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administracion de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<MovimientosDePlataformaResponse> listar(
			@Parameter(description = "Texto a buscar en el nombre del centro, el detalle, la nota o el origen (Manual, Mercado Pago, Debito automatico) del movimiento") @RequestParam(required = false) String q,
			@Parameter(description = "COBRO o CARGO", schema = @Schema(allowableValues = {"COBRO", "CARGO"}))
			@RequestParam(required = false) String tipo,
			@Parameter(description = "MANUAL, MERCADO_PAGO o DEBITO_AUTOMATICO",
					schema = @Schema(allowableValues = {"MANUAL", "MERCADO_PAGO", "DEBITO_AUTOMATICO"}))
			@RequestParam(required = false) String origen,
			@Parameter(description = "VIGENTE, ANULADO, PENDIENTE o PAGADO",
					schema = @Schema(allowableValues = {"VIGENTE", "ANULADO", "PENDIENTE", "PAGADO"}))
			@RequestParam(required = false) String estado,
			@Parameter(description = "Desde este dia de Cordoba, inclusive", example = "2026-11-01")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
			@Parameter(description = "Hasta este dia de Cordoba, inclusive", example = "2026-11-30")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
			@Parameter(description = "Numero de pagina, base cero", example = "0")
			@RequestParam(defaultValue = ApiPaging.PAGINA_POR_DEFECTO) int page,
			@Parameter(description = "Elementos por pagina, acotado a 100", example = "20")
			@RequestParam(defaultValue = ApiPaging.TAMANO_POR_DEFECTO) int size) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		Filtro filtro = new Filtro(q, valor(tipo, "COBRO", "CARGO"), valor(origen, "MANUAL", "MERCADO_PAGO", "DEBITO_AUTOMATICO"),
				valor(estado, "VIGENTE", "ANULADO", "PENDIENTE", "PAGADO"), desde, hasta);
		int pagina = ApiPaging.pagina(page);
		int tamano = ApiPaging.tamano(size);
		return ResponseEntity.ok(MovimientosDePlataformaResponse.from(
				movimientos.buscar(filtro, pagina, tamano), pagina, tamano));
	}

	/** Un filtro de vocabulario cerrado: vacio no filtra, fuera del vocabulario es 400. */
	private static String valor(String recibido, String... admitidos) {
		if (recibido == null || recibido.isBlank()) {
			return null;
		}
		for (String admitido : admitidos) {
			if (admitido.equals(recibido)) {
				return admitido;
			}
		}
		throw new IllegalArgumentException("Valor de filtro no admitido: " + recibido);
	}
}
