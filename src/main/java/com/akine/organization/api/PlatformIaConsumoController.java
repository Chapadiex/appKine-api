package com.akine.organization.api;

import com.akine.organization.api.dto.PantallaDeConsumoDeIaResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IaConsumoService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/** Pantalla de consumo de IA de la plataforma: un mes, una fila por cliente con IA integrada. Solo plataforma. */
@RestController
@RequestMapping(path = "/api/v1/platform/ia",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "IA integrada (plataforma)",
		description = "Workspace, clave y modelo de Anthropic de los centros con IA integrada")
public class PlatformIaConsumoController {

	private final IaConsumoService consumo;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlatformIaConsumoController(IaConsumoService consumo, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.consumo = consumo;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping("/consumo")
	@Operation(operationId = "getConsumoDeIaDePlataforma", summary = "Consumo de IA del mes de los clientes con IA integrada",
			description = "Una fila por cliente con IA integrada: consultas, costo estimado, costo oficial de Anthropic "
					+ "(si hay), cupo, porcentaje y estado (ACTIVO, CERCA_DEL_CUPO, CUPO_AGOTADO, FALTA_LA_CLAVE), mas "
					+ "totales. Los clientes con cuenta propia no aparecen: su consumo es del centro. Sin `mes`, el mes en "
					+ "curso (UTC). Un mes mal formado, 400. Solo administracion de plataforma.")
	public PantallaDeConsumoDeIaResponse getConsumoDeIaDePlataforma(
			@Parameter(description = "Mes AAAA-MM", example = "2026-12") @RequestParam(required = false) String mes) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		YearMonth elegido;
		try {
			elegido = mes == null || mes.isBlank() ? YearMonth.now(Clock.systemUTC().withZone(ZoneOffset.UTC))
					: YearMonth.parse(mes.strip());
		}
		catch (DateTimeParseException e) {
			throw new IllegalArgumentException("Mes mal formado, se espera AAAA-MM: " + mes);
		}
		return PantallaDeConsumoDeIaResponse.de(consumo.pantalla(elegido));
	}
}
