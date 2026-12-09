package com.akine.organization.api;

import com.akine.organization.api.dto.CargarClaveDeAnthropicRequest;
import com.akine.organization.api.dto.PruebaDeClaveResponse;
import com.akine.organization.api.dto.ServicioDeIaResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ServicioDeIaService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * El servicio de IA del centro: la modalidad que le da su plan y, con cuenta propia, su clave de Anthropic
 * (docs/diseno/AKINE-ia-con-key-propia.md). Leer la modalidad alcanza con ser miembro vigente; los datos de la clave
 * y todo lo que la cambia son del ORG_ADMIN ({@code tenant:update}). La clave entra por
 * {@code PUT .../ia/servicio/clave} y no vuelve a salir.
 */
@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/ia/servicio",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Servicio de IA del centro",
		description = "Como tiene IA el centro segun su plan y, con cuenta propia, su clave de Anthropic")
public class ServicioDeIaController {

	private final ServicioDeIaService servicio;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public ServicioDeIaController(ServicioDeIaService servicio, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.servicio = servicio;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(operationId = "getServicioDeIa", summary = "Como tiene IA el centro",
			description = "La modalidad que le da el plan: INTEGRADA (la plataforma presta la IA con su propia clave), "
					+ "PROPIA (el centro carga su clave de Anthropic) o NINGUNA. Requiere ser miembro vigente. "
					+ "Con PROPIA, el ORG_ADMIN ve ademas los ultimos cuatro caracteres de la clave, quien la "
					+ "cargo y cuando; nunca la clave. Un centro con IA integrada no ve nada de la credencial de la "
					+ "plataforma.")
	public ServicioDeIaResponse getServicioDeIa(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireMember(actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ServicioDeIaResponse.de(servicio.ver(orgId, actor.accountId()));
	}

	@PutMapping(path = "/clave", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cargarClaveDeAnthropic", summary = "Cargar la clave de API de Anthropic del centro",
			description = """
					Solo con IA propia; con IA integrada o sin IA, 409 `ia-modalidad-no-permite-clave`. \
					Verifica la clave con Anthropic (consulta el modelo, sin generar texto ni gastar tokens) y, si \
					la acepta, la guarda cifrada y reemplaza a la anterior. Solo claves de API (`sk-ant-api...`): \
					un token de suscripcion o una clave de administracion responden 400. Una clave que Anthropic \
					rechaza, 400 `validation-error`; si no se pudo hablar con Anthropic, 503 `clave-no-verificada` y \
					no se guarda nada. Mas de seis verificaciones en diez minutos, 429 `rate-limited`. Requiere \
					`tenant:update`.""")
	public ServicioDeIaResponse cargarClaveDeAnthropic(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@RequestBody @Valid CargarClaveDeAnthropicRequest request) {
		ApiActor actor = exigirEditor(orgId);
		return ServicioDeIaResponse.de(servicio.cargarClave(orgId, actor.accountId(), request.clave()));
	}

	@DeleteMapping(path = "/clave")
	@Operation(operationId = "borrarClaveDeAnthropic", summary = "Borrar la clave de Anthropic del centro",
			description = "Solo con IA propia (si no, 409 `ia-modalidad-no-permite-clave`). Borra la clave: "
					+ "la IA del centro no responde hasta que cargue otra. Requiere `tenant:update`.")
	public ServicioDeIaResponse borrarClaveDeAnthropic(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = exigirEditor(orgId);
		return ServicioDeIaResponse.de(servicio.borrarClave(orgId, actor.accountId()));
	}

	@PostMapping(path = "/clave/prueba")
	@Operation(operationId = "probarClaveDeAnthropic", summary = "Probar la clave de Anthropic guardada",
			description = "Solo con IA propia (si no, 409 `ia-modalidad-no-permite-clave`). Vuelve a verificar "
					+ "la clave con Anthropic, sin generar texto ni cambiar nada. Sin clave cargada, 409 `conflict`. "
					+ "Cuenta para el limite de verificaciones. Requiere `tenant:update`.")
	public PruebaDeClaveResponse probarClaveDeAnthropic(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		exigirEditor(orgId);
		return PruebaDeClaveResponse.de(servicio.probar(orgId));
	}

	private ApiActor exigirEditor(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor;
	}
}
