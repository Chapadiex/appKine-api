package com.akine.organization.api;

import com.akine.organization.api.dto.ReportePlataformaResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ReportePlataformaService;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/** Reporte de la plataforma (01/12/2026). Como el resto de /platform, 403 a quien no es de plataforma. */
@RestController
@Tag(name = "Plataforma",
		description = "Administracion de la plataforma: acceso de soporte y roles globales")
public class PlatformReporteController {

	private final ReportePlataformaService reporte;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlatformReporteController(ReportePlataformaService reporte, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.reporte = reporte;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping(path = "/api/v1/platform/reporte", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getReporteDePlataforma",
			summary = "Reporte de la plataforma en un solo tablero",
			description = "Indicadores del momento, serie por mes (cobrado, vencido sin renovar, altas, bajas, "
					+ "cambios de plan), centros por tipo, embudo de pruebas gratis, vencimientos próximos y "
					+ "cargos pendientes. Plan, servicio e IA recortan los centros; desde y hasta (AAAA-MM) "
					+ "recortan las series y el embudo. Sin rango, los últimos 12 meses. Reservado a la "
					+ "administración de plataforma.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Reporte",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ReportePlataformaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Un mes mal formado o un servicio fuera de vocabulario",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Reservado a la administración de plataforma",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ReportePlataformaResponse> ver(
			@Parameter(description = "Primer mes, AAAA-MM", example = "2026-01") @RequestParam(required = false) String desde,
			@Parameter(description = "Último mes, AAAA-MM", example = "2026-12") @RequestParam(required = false) String hasta,
			@Parameter(description = "Código del plan") @RequestParam(required = false) String plan,
			@Parameter(description = "Servicio contratado") @RequestParam(required = false) Servicio servicio,
			@Parameter(description = "true con IA, false sin IA") @RequestParam(required = false) Boolean ia) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return ResponseEntity.ok(ReportePlataformaResponse.from(reporte.generar(new ReportePlataformaService.Filtro(
				mes(desde), mes(hasta), plan == null || plan.isBlank() ? null : plan, servicio, ia))));
	}

	private static YearMonth mes(String valor) {
		if (valor == null || valor.isBlank()) {
			return null;
		}
		try {
			return YearMonth.parse(valor.strip());
		} catch (DateTimeParseException e) {
			throw new IllegalArgumentException("Mes mal formado, se espera AAAA-MM: " + valor);
		}
	}
}
