package com.akine.organization.api;

import com.akine.organization.api.dto.CambiarModeloDeIaRequest;
import com.akine.organization.api.dto.CargarClaveDeAnthropicRequest;
import com.akine.organization.api.dto.ConsumoDeIaResponse;
import com.akine.organization.api.dto.FijarCupoDeIaRequest;
import com.akine.organization.api.dto.HistorialDeIaResponse;
import com.akine.organization.api.dto.IaDePlataformaResponse;
import com.akine.organization.api.dto.PruebaDeClaveResponse;
import com.akine.organization.api.dto.RegistrarWorkspaceDeIaRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.IaConsumoService;
import com.akine.organization.application.IaDePlataformaService;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * La IA integrada de cada centro, operada por el administrador de plataforma
 * (docs/diseno/AKINE-ia-con-key-propia.md). Solo {@code PLATAFORMA_ADMIN}: cualquier otro actor recibe 403, y la
 * ruta no depende del contexto del centro. Todo queda auditado, sin la clave.
 */
@RestController
@RequestMapping(path = "/api/v1/platform/organizations/{orgId}/ia",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "IA integrada (plataforma)",
		description = "Workspace, clave y modelo de Anthropic de los centros con IA integrada")
public class PlatformIaController {

	private final IaDePlataformaService servicio;
	private final IaConsumoService consumo;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public PlatformIaController(IaDePlataformaService servicio, IaConsumoService consumo,
			AuthorizationGuard authorizationGuard, TenantContextHolder tenantContextHolder) {
		this.servicio = servicio;
		this.consumo = consumo;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(operationId = "getIaDePlataforma", summary = "La IA del centro, para la administracion de plataforma",
			description = "La modalidad que le da el plan. Con IA integrada: estado (FALTA_CLAVE, ACTIVA, NO_FUNCIONA), "
					+ "workspace, ultimos cuatro de la clave, modelo, ultima consulta respondida y ultimo error del "
					+ "asistente (de la auditoria, sin contenidos). Con cuenta propia o sin IA, **solo la modalidad**: la "
					+ "plataforma no ve consumo, modelo ni datos de la clave del centro. Solo administracion de "
					+ "plataforma; la lectura se audita.")
	public IaDePlataformaResponse getIaDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = exigirPlataforma();
		return IaDePlataformaResponse.de(servicio.ver(orgId, actor.accountId()));
	}

	@PostMapping(path = "/workspace", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "registrarWorkspaceDeIa", summary = "Crear o registrar el workspace de Anthropic del centro",
			description = "Solo con IA integrada (si no, 409 `ia-no-incluida`). Con `workspaceId` registra el workspace "
					+ "que el administrador creo a mano en Claude Console. Sin el, con la Admin API configurada "
					+ "(AKINE_ANTHROPIC_ADMIN_KEY), lo crea en Anthropic con el nombre `akine-centro-<orgId>-<slug>`; "
					+ "sin Admin API, 400. Si el centro ya tiene workspace (por ejemplo, porque volvio a la IA integrada), "
					+ "sin `workspaceId` o con el mismo se reusa sin crear otro, y con otro id se reemplaza (auditado). "
					+ "Falla de la Admin API: 409, 502 o 503 `admin-de-anthropic`.")
	public IaDePlataformaResponse registrarWorkspaceDeIa(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@RequestBody(required = false) @Valid RegistrarWorkspaceDeIaRequest request) {
		ApiActor actor = exigirPlataforma();
		var pedido = request == null ? new RegistrarWorkspaceDeIaRequest(null, null) : request;
		return IaDePlataformaResponse.de(
				servicio.registrarWorkspace(orgId, actor.accountId(), pedido.workspaceId(), pedido.nombre()));
	}

	@PutMapping(path = "/clave", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cargarClaveDeIaDePlataforma", summary = "Cargar la clave de Anthropic del centro",
			description = """
					Solo con IA integrada (si no, 409 `ia-no-incluida`). Misma limpieza y mismos rechazos que la carga \
					del centro: solo claves de API; un token de suscripcion o una clave de administracion responden 400. \
					La verifica con Anthropic con el modelo del centro (400 si la rechaza, 503 `clave-no-verificada` si \
					no responde). Con la Admin API configurada exige workspace registrado y comprueba ademas que la clave \
					pertenezca a ese workspace (comparando la pista parcial que devuelve Anthropic; una clave de otro \
					workspace es 400) y guarda su id para archivarla despues. Sin Admin API solo verifica que \
					funcione. Mas de seis verificaciones en diez minutos, 429.""")
	public IaDePlataformaResponse cargarClaveDeIaDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@RequestBody @Valid CargarClaveDeAnthropicRequest request) {
		ApiActor actor = exigirPlataforma();
		return IaDePlataformaResponse.de(servicio.cargarClave(orgId, actor.accountId(), request.clave()));
	}

	@PostMapping(path = "/clave/prueba")
	@Operation(operationId = "probarClaveDeIaDePlataforma", summary = "Probar la clave de Anthropic guardada",
			description = "Solo con IA integrada (si no, 409 `ia-no-incluida`). Vuelve a verificar la clave con Anthropic, "
					+ "sin generar texto ni cambiar nada. Sin clave cargada, 409 `conflict`. Cuenta para el limite de "
					+ "verificaciones. Se audita.")
	public PruebaDeClaveResponse probarClaveDeIaDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = exigirPlataforma();
		return PruebaDeClaveResponse.de(servicio.probar(orgId, actor.accountId()));
	}

	@PutMapping(path = "/modelo", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cambiarModeloDeIaDePlataforma", summary = "Cambiar el modelo del centro",
			description = "Solo con IA integrada. Se puede elegir antes de cargar la clave: queda guardado y la "
					+ "carga lo usa. Lista cerrada de configuracion (por defecto `claude-sonnet-5-5` y `claude-haiku-5-5`, ver "
					+ "`modelosPermitidos`); otro valor, 400. Con clave cargada la verifica contra el modelo nuevo antes de guardar.")
	public IaDePlataformaResponse cambiarModeloDeIaDePlataforma(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@RequestBody @Valid CambiarModeloDeIaRequest request) {
		ApiActor actor = exigirPlataforma();
		return IaDePlataformaResponse.de(servicio.cambiarModelo(orgId, actor.accountId(), request.modelo()));
	}

	@PutMapping(path = "/cupo", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "fijarCupoDeIa", summary = "Fijar el cupo mensual de IA del centro",
			description = "Solo con IA integrada (si no, 409 `ia-no-incluida`). Fija el cupo mensual en dolares desde ahora: "
					+ "agrega un tramo a la historia del cupo y no modifica los anteriores. Al llegar el consumo estimado del "
					+ "mes al cupo, la IA del centro se detiene hasta el mes siguiente (o hasta que se suba el cupo). Sin cupo "
					+ "fijado rige el del despliegue. Devuelve el mes en curso. Auditado.")
	public ConsumoDeIaResponse fijarCupoDeIa(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@RequestBody @Valid FijarCupoDeIaRequest request) {
		ApiActor actor = exigirPlataforma();
		return ConsumoDeIaResponse.deLaPlataforma(consumo.fijarCupo(orgId, actor.accountId(), request.cupoUsd()));
	}

	@GetMapping(path = "/historial")
	@Operation(operationId = "getHistorialDeIa", summary = "Historial mensual de IA del centro",
			description = "Solo con IA integrada (si no, 409 `ia-no-incluida`). Un item por mes, del mas reciente al mas "
					+ "viejo, con consultas, costo estimado y por modelo, costo oficial de Anthropic (si hay), cupo que "
					+ "regia al terminar el mes y porcentaje usado. Nada se borra. Paginado.")
	public HistorialDeIaResponse getHistorialDeIa(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Parameter(description = "Pagina, desde 0") @RequestParam(defaultValue = "0") int page,
			@Parameter(description = "Tamano de pagina (maximo 100)") @RequestParam(defaultValue = "12") int size) {
		exigirPlataforma();
		return HistorialDeIaResponse.de(consumo.historial(orgId, page, size));
	}

	private ApiActor exigirPlataforma() {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requirePlatformAdmin(actor.platformAdmin());
		return actor;
	}
}
