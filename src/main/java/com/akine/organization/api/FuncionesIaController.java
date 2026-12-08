package com.akine.organization.api;

import com.akine.organization.api.dto.AceptarConsentimientoIaRequest;
import com.akine.organization.api.dto.FuncionesIaResponse;
import com.akine.organization.api.dto.TextoConsentimientoIaResponse;
import com.akine.organization.api.dto.UpdateFuncionesIaRequest;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.FuncionesIaService;
import com.akine.organization.application.TextoDelConsentimientoIa;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


/**
 * Funciones de IA del centro y estado del servidor de modelos.
 *
 * <p>Leer que funciones estan activas alcanza con ser miembro vigente: la aplicacion de todos los
 * roles lo necesita para mostrar u ocultar el asistente, la biblioteca y la evolucion. Cambiarlas, y
 * mirar o ejercitar el motor, exige {@code tenant:update}: solo el ORG_ADMIN.
 */
@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/ia", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Inteligencia artificial del centro",
		description = "Que funciones de IA usa el centro")
public class FuncionesIaController {

	private final FuncionesIaService funcionesIaService;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;
	private final TextoDelConsentimientoIa textoDelConsentimiento;

	public FuncionesIaController(
			FuncionesIaService funcionesIaService,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder,
			TextoDelConsentimientoIa textoDelConsentimiento) {
		this.funcionesIaService = funcionesIaService;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
		this.textoDelConsentimiento = textoDelConsentimiento;
	}

	@GetMapping
	@Operation(
			operationId = "getFuncionesIaDeOrganizacion",
			summary = "Funciones de IA del centro",
			description = "Por cada funcion: si el servidor la ofrece, si el centro la quiere y si queda "
					+ "activa. Requiere ser miembro vigente. Un centro que nunca la edito responde todo lo "
					+ "que ofrece el servidor como activo, con version 0.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Funciones de IA",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = FuncionesIaResponse.class))),
			@ApiResponse(responseCode = "403", description = "No hay sesion autenticada o falta el contexto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<FuncionesIaResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireMember(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(FuncionesIaResponse.from(funcionesIaService.ver(orgId)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "updateFuncionesIaDeOrganizacion",
			summary = "Elegir que funciones de IA usa el centro",
			description = """
					Reemplazo completo de los cuatro interruptores. Requiere tenant:update (solo el \
					ORG_ADMIN). Prender una funcion que el servidor no ofrece se guarda igual y queda \
					inactiva hasta que el despliegue la tenga. Apagar EVOLUCION o BIBLIOTECA deja \
					inactivas las SUGERENCIAS sin tocar su interruptor.

					La version enviada se compara antes de mutar; si quedo vieja, 409 \
					concurrent-modification.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Funciones actualizadas, con la version nueva",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = FuncionesIaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta algun interruptor o la version",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja: releer y reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<FuncionesIaResponse> actualizar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody UpdateFuncionesIaRequest request) {
		ApiActor actor = exigirEditor(orgId);
		return ResponseEntity.ok(FuncionesIaResponse.from(funcionesIaService.actualizar(orgId,
				request.asistente(), request.evolucion(), request.sugerencias(), request.biblioteca(),
				request.version(), actor.accountId())));
	}

	@GetMapping("/consentimiento")
	@Operation(
			operationId = "getConsentimientoIa",
			summary = "Texto vigente del consentimiento de IA",
			description = "El texto que el centro tiene que aceptar para usar cualquier funcion de IA "
					+ "(Ley 25.326), con su version. Requiere ser miembro vigente. Version vacia: el "
					+ "despliegue no exige consentimiento.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Texto y version",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = TextoConsentimientoIaResponse.class))),
			@ApiResponse(responseCode = "403", description = "No hay sesion autenticada o falta el contexto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TextoConsentimientoIaResponse> verConsentimiento(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireMember(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return ResponseEntity.ok(new TextoConsentimientoIaResponse(
				textoDelConsentimiento.version(), textoDelConsentimiento.texto()));
	}

	@PostMapping(path = "/consentimiento", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "aceptarConsentimientoIa",
			summary = "Aceptar el consentimiento de IA en nombre del centro",
			description = """
					Guarda quien acepto, cuando y que version del texto. Requiere tenant:update (solo el \
					ORG_ADMIN). Sin una aceptacion de la version vigente ninguna funcion de IA queda \
					activa. Aceptar de nuevo la misma version no agrega otra aceptacion.

					Si la version enviada no es la vigente (el texto cambio mientras se leia), 409 \
					concurrent-modification: releer el texto y aceptar de nuevo.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Aceptado: las funciones de IA del centro, ya con el consentimiento",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = FuncionesIaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta la version",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada no es la vigente: releer el texto",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<FuncionesIaResponse> aceptarConsentimiento(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody AceptarConsentimientoIaRequest request) {
		ApiActor actor = exigirEditor(orgId);
		return ResponseEntity.ok(FuncionesIaResponse.from(
				funcionesIaService.aceptarConsentimiento(orgId, request.version(), actor.accountId())));
	}

	private ApiActor exigirEditor(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor;
	}
}
