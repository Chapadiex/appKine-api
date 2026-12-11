package com.akine.organization.api;

import com.akine.organization.api.dto.AuthorizedContextResponse;
import com.akine.organization.api.dto.EffectivePermissionsResponse;
import com.akine.organization.api.dto.MyPlatformRoleResponse;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.spi.AccountContextDirectory;
import com.akine.organization.spi.ActiveContext;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/**
 * Contextos de trabajo de la cuenta autenticada.
 *
 * <h2>Por que este endpoint no exige contexto de tenant</h2>
 * Es el endpoint con el que el usuario averigua QUE contextos tiene. Exigirle uno para poder
 * elegirlo seria el mismo bucle que el 403 de contexto faltante existe para evitar. Por eso
 * {@code TenantContextFilter} lo tiene exceptuado por ruta exacta, y por eso la respuesta se
 * arma solo con la identidad del principal.
 *
 * <h2>Por que no se publica la seleccion de contexto en 01.01</h2>
 * <b>Decision D-6, no un olvido.</b> Cambiar de contexto tiene que renovar el token, y el token
 * es del modulo {@code identity}. Si 01.01 publicara {@code PUT /me/active-context}, el frontend
 * necesitaria dos round-trips —persistir el contexto y despues pedir el token— y quedaria una
 * ventana con el puntero ya cambiado y el token viejo. Peor: cuando 01.02 publique el suyo,
 * este quedaria redundante y habria que retirarlo, que es un cambio incompatible de contrato
 * sobre un endpoint ya publicado.
 * <p>La seleccion se expone unicamente por {@code spi}
 * ({@code AccountContextDirectory.selectContext}), y 01.02 publica
 * {@code POST /api/v1/auth/context}: un endpoint, un round-trip, sin romper nada despues.
 * {@code GET /me/active-context} tampoco se publica aca —sin token renovado no tiene consumidor
 * real.
 *
 * <p>Capa {@code api}: solo HTTP. La validacion de vigencia de cada membership la hace
 * {@code application}, contra la base y sin cache.
 */
@RestController
@RequestMapping(path = "/api/v1/me", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Mi cuenta", description = "Contextos de trabajo habilitados para la cuenta autenticada")
public class MeContextController {

	private final AccountContextDirectory accountContextDirectory;
	private final PermissionEvaluator permissionEvaluator;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public MeContextController(
			AccountContextDirectory accountContextDirectory,
			PermissionEvaluator permissionEvaluator,
			AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.accountContextDirectory = accountContextDirectory;
		this.permissionEvaluator = permissionEvaluator;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping("/contexts")
	@Operation(
			operationId = "listMyContexts",
			summary = "Contextos de trabajo habilitados",
			description = """
					Devuelve los pares Organizacion + Consultorio en los que la cuenta tiene una \
					membership vigente y cuya organizacion admite operar. Es lo que alimenta la \
					pantalla de seleccion de contexto.

					Cada elemento trae los nombres junto a los ids porque este listado es \
					exactamente lo que el usuario ve para elegir: resolverlos con llamadas \
					adicionales exigiria pedir datos de organizaciones antes de tener contexto en \
					ninguna.

					No requiere contexto de tenant: es el endpoint con el que se averigua que \
					contextos hay. Devuelve una lista vacia —no un error— cuando la cuenta todavia \
					no tiene ninguno; el frontend distingue 'no elegiste' de 'no tenes donde'.

					lastSelected marca el ultimo contexto elegido, revalidado: si dejo de estar \
					habilitado no lo trae ninguno.

					Al final van, con sinAcceso=true, los contextos de los centros cerrados por falta \
					de pago: solo quien tiene tenant:update en el centro puede elegirlos, y ese contexto solo \
					alcanza las operaciones de pago (para el resto responde 404). Estan para que la \
					pantalla muestre el motivo en vez de hacer desaparecer el centro. Despues van, \
					tambien con sinAcceso=true, los de centros con la suscripcion CANCELADA: esos no \
					se eligen nunca (POST /api/v1/auth/context responde 404). motivoSinAcceso \
					distingue los dos casos: FALTA_DE_PAGO o CANCELADA.

					Este endpoint no cambia el contexto activo. Seleccionarlo renueva el token, y \
					eso lo publica el modulo de identidad en 01.02 como POST /api/v1/auth/context.""")
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Contextos habilitados. Lista vacia si la cuenta no tiene ninguno",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							array = @ArraySchema(
									schema = @Schema(implementation = AuthorizedContextResponse.class)))),
			@ApiResponse(
					responseCode = "403",
					description = "No hay sesion autenticada. Nunca 401: un 401 haria que el cliente "
							+ "descarte el token y entre en un bucle de login",
					content = @Content(
							mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<AuthorizedContextResponse>> contexts() {
		ApiActor actor = ApiActor.current(tenantContextHolder);

		Optional<ActiveContext> ultimo = accountContextDirectory.activeContext(actor.accountId());
		List<AuthorizedContextResponse> contextos = java.util.stream.Stream.of(
				accountContextDirectory.authorizedContexts(actor.accountId()).stream()
						.map(contexto -> AuthorizedContextResponse.from(contexto, ultimo)),
				accountContextDirectory.contextosSinAcceso(actor.accountId()).stream()
						.map(AuthorizedContextResponse::sinAcceso),
				accountContextDirectory.contextosCancelados(actor.accountId()).stream()
						.map(AuthorizedContextResponse::cancelada))
				.flatMap(java.util.function.Function.identity())
				.toList();

		return ResponseEntity.ok(contextos);
	}

	@GetMapping("/permissions")
	@Operation(
			operationId = "getMyPermissions",
			summary = "Permisos efectivos en el contexto activo",
			description = """
					Devuelve los codigos del catalogo que la cuenta tiene vigentes en la \
					organizacion y la sede de su contexto activo, ya resueltos: rol base, permisos \
					adicionales vigentes y acceso de soporte, todo aplanado en un array. El \
					cliente no compone nada.

					Se resuelve CONTRA LA BASE en cada llamada, no contra lo que porta el token. \
					Un permiso revocado hace un minuto ya no aparece aca, aunque el access token \
					siga siendo valido: leer del token daria una respuesta correcta al momento del \
					login y falsa despues.

					organizationScopedPermissions dice cuales de esos permisos valen para el centro \
					entero y no solo para la sede del contexto: es lo que exigen las pantallas de \
					todo el centro.

					Es insumo de UX, no un mecanismo de seguridad. Cada pantalla que el frontend \
					oculte con esto esta igualmente protegida en el backend; si esta lista \
					mintiera, lo unico que pasaria es que se veria un boton que despues responde \
					403.

					Exige contexto de trabajo. Sin el la respuesta es 403 missing-tenant-context, \
					NUNCA 401: el interceptor del frontend borra el token ante cualquier 401 y \
					arranca un bucle de login.""")
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Permisos efectivos. Array vacio si la cuenta no tiene ninguno "
							+ "en este contexto",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = EffectivePermissionsResponse.class))),
			@ApiResponse(
					responseCode = "403",
					description = "No hay sesion autenticada, o no hay contexto de trabajo "
							+ "seleccionado (missing-tenant-context). Nunca 401",
					content = @Content(
							mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<EffectivePermissionsResponse> permissions() {
		ApiActor actor = ApiActor.current(tenantContextHolder);

		Long organizationId = actor.contextOrganizationId();
		if (organizationId == null) {
			// Solo llega aca un PLATFORM_ADMIN: TenantContextFilter deja pasar sin contexto a
			// quien opera por encima de los tenants, y para todos los demas ya respondio el.
			throw new MissingTenantContextException(
					"Los permisos efectivos se calculan sobre un contexto de trabajo");
		}

		Long consultorioId = authorizationGuard.consultorioDelContexto();
		return ResponseEntity.ok(EffectivePermissionsResponse.of(
				permissionEvaluator.effectivePermissions(actor.accountId(), organizationId, consultorioId),
				permissionEvaluator.ownScopedPermissions(actor.accountId(), organizationId, consultorioId),
				permissionEvaluator.organizationScopedPermissions(actor.accountId(), organizationId, consultorioId)));
	}

	@GetMapping("/platform-role")
	@Operation(
			operationId = "getMyPlatformRole",
			summary = "Si la cuenta administra la plataforma",
			description = """
					Responde si la cuenta autenticada tiene un rol de plataforma vigente. Es lo \
					que el frontend consulta para decidir si muestra la consola de plataforma \
					(bandeja de solicitudes de catalogo, catalogo global) o el selector de \
					contexto.

					El rol NO sale del token: se revalida contra la base en este mismo request, \
					asi que un rol revocado hace un minuto ya responde false aunque el access \
					token siga vigente.

					No requiere contexto de tenant: se consulta con el token pre_context, antes \
					de elegir donde trabajar. Con sesion responde siempre 200 —false no es un \
					error—. No se audita: es la cuenta preguntando por si misma.

					Es insumo de UX, no un mecanismo de seguridad: cada endpoint de plataforma \
					verifica el rol por su cuenta.""")
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Si la cuenta tiene el rol de plataforma vigente",
					content = @Content(
							mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = MyPlatformRoleResponse.class))),
			@ApiResponse(
					responseCode = "403",
					description = "No hay sesion autenticada. Nunca 401",
					content = @Content(
							mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<MyPlatformRoleResponse> platformRole() {
		// El principal lo armo JwtAuthenticationFilter revalidando platform_role en este mismo
		// request (ADR-0020): no hace falta otra consulta, y leer el claim del token seria
		// convertir la ventana de revocacion del permiso mas alto en el TTL del token.
		return ResponseEntity.ok(new MyPlatformRoleResponse(
				ApiActor.current(tenantContextHolder).platformAdmin()));
	}
}
