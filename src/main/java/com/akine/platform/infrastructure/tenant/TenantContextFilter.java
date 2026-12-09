package com.akine.platform.infrastructure.tenant;

import com.akine.platform.spi.problem.ProblemType;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import com.akine.platform.infrastructure.observability.ClavesDeMdc;
import com.akine.platform.infrastructure.security.FallaEnFiltro;
import com.akine.platform.infrastructure.security.RequestPaths;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.HostDelPedido;
import com.akine.platform.spi.tenant.HostDelPedidoHttp;
import com.akine.platform.spi.tenant.MembershipDirectory;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantMembership;
import com.akine.platform.spi.tenant.TenantOperationalStatus;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolucion del contexto multi-tenant del request. Es la pieza de seguridad de AKINE-01.01.
 *
 * <h2>Que garantiza</h2>
 * <ol>
 *   <li>Ninguna consulta cruza tenants: el {@code organizationId} que usan los repositorios
 *       sale del contexto que publica este filtro, no de un parametro del cliente.</li>
 *   <li><b>Ventana de revocacion cero (T-7):</b> la membership se revalida contra la base en
 *       CADA request, sin cache. Un token criptograficamente valido cuya membership fue
 *       revocada deja de funcionar en el request siguiente.</li>
 * </ol>
 *
 * <h2>Los claims son un hint, nunca autoridad (RN-M01-003)</h2>
 * El token trae {@code organizationId} y {@code consultorioId}, pero firmarlos no los mantiene
 * verdaderos: solo dicen QUE contexto se esta pidiendo. Quien decide si ese contexto es
 * accesible es {@link MembershipDirectory}, leyendo la base ahora.
 *
 * <h2>Codigos de estado: por que 403 y no 401 cuando falta contexto</h2>
 * <p><b>Esto no es una preferencia estetica: cambiarlo a 401 reintroduce un bug conocido
 * (B-2).</b> El interceptor del frontend hace
 * {@code if (error.status === 401) tokenStore.clear()}. Un usuario recien autenticado que
 * todavia no eligio contexto recibiria 401, el interceptor le borraria el token y lo mandaria
 * de vuelta al login, donde volveria a autenticarse, volveria a no tener contexto y volveria a
 * recibir 401: bucle cerrado, la aplicacion es inusable.
 * <p>Ademas es incorrecto semanticamente. 401 significa "no se quien sos". Aca sabemos
 * perfectamente quien es: esta autenticado. Lo que falta es que elija DONDE trabaja, y eso es
 * una condicion de autorizacion, no de autenticacion. Por eso <b>403</b> con
 * {@code type = https://akine.app/problems/missing-tenant-context}: el frontend ramifica por
 * {@code type} y redirige a la seleccion de contexto sin tocar el token.
 * <p>Si alguna vez alguien "corrige" esto de vuelta a 401 porque le parece mas logico, este
 * parrafo existe para que lo lea antes.
 *
 * <h2>Cross-tenant es 404, nunca 403</h2>
 * Pedir un consultorio de otra organizacion, o uno inexistente, o tener la membership vencida,
 * dan todos <b>404 {@code not-found}</b>. Un 403 confirmaria que el recurso existe pero es de
 * otro: eso es filtrar la existencia de datos ajenos, que sobre datos clinicos es una fuga en
 * si misma. Para quien no tiene acceso, el recurso simplemente no existe.
 *
 * <h2>Suscripcion suspendida</h2>
 * {@code SUSPENDIDA} permite lecturas y administracion, y rechaza mutaciones de negocio con
 * <b>409 {@code subscription-suspended}</b> (RN-M01-002: suspender bloquea, jamas destruye).
 * {@code CANCELADA} y {@code BAJA} no permiten usar el contexto: 404.
 *
 * <h2>Orden en la cadena de filtros</h2>
 * Este filtro corre DESPUES de la autenticacion. En 01.01 la cadena todavia es permisiva y no
 * existe el filtro JWT; cuando 01.02 lo agregue, el orden esperado es:
 * <pre>
 *   SecurityContextHolderFilter -> [01.02] JwtAuthenticationFilter -> AuthorizationFilter
 *       -> TenantContextFilter -> DispatcherServlet
 * </pre>
 * Si este filtro corriera antes de la autenticacion nunca encontraria principal y dejaria pasar
 * todo sin contexto.
 */
public class TenantContextFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(TenantContextFilter.class);

	private static final URI MISSING_TENANT_CONTEXT =
			ProblemType.MISSING_TENANT_CONTEXT.uri();
	private static final URI NOT_FOUND = ProblemType.NOT_FOUND.uri();
	private static final URI SUBSCRIPTION_SUSPENDED =
			ProblemType.SUBSCRIPTION_SUSPENDED.uri();

	/**
	 * Rutas que operan con identidad autenticada pero SIN contexto de tenant.
	 *
	 * <p>{@code /api/v1/me/contexts} esta aca por necesidad logica: es el endpoint con el que
	 * el usuario averigua que contextos tiene. Exigirle contexto para poder elegir contexto
	 * seria el mismo bucle que evita el 403 de arriba.
	 *
	 * <p>{@code /api/v1/me/platform-role} (AKINE-A-7) por el mismo motivo, un paso antes: el
	 * frontend lo consulta con el token {@code pre_context} para decidir si muestra la consola
	 * de plataforma o el selector de contexto. Filtrado, una cuenta de tenant sin contexto
	 * recibiria 403 {@code missing-tenant-context} en vez de {@code false}. La respuesta sale
	 * del principal, no de ningun dato de tenant.
	 */
	private static final List<String> RUTAS_EXACTAS_EXCEPTUADAS = List.of(
			"/api/v1/version",
			"/api/v1/me/contexts",
			"/api/v1/me/platform-role",
			// DP-45 punto 3: perfil propio. Se consulta tambien sin contexto; si hay, viaja en el
			// cuerpo.
			"/api/v1/me",
			// DP-45: los terminos vigentes son publicos y no son de ningun tenant. Sin esto, la
			// pantalla que los lea con un token pre_context recibiria 403 missing-tenant-context.
			"/api/v1/terms",
			// 19/11/2026: los terminos de la propia cuenta. Se aceptan apenas se inicia sesion,
			// antes de elegir sede: la aceptacion es de la persona, no de un tenant.
			"/api/v1/me/terminos",
			// 27/11/2026: las notificaciones de Mercado Pago son publicas y no son de ningun tenant.
			"/api/v1/public/mercadopago/notificaciones",
			// 09/12/2026: donde esta parado el frontend. Publico, y lo consulta tambien con sesion.
			"/api/v1/public/host-context");

	/**
	 * Prefijos exceptuados. Actuator y la documentacion del contrato son infraestructura, no
	 * negocio.
	 *
	 * <p><b>{@code /api/v1/auth} completo, y no solo login y refresh.</b> 01.02 declaraba esos
	 * dos previendo la etapa; al publicarse los controllers quedo claro que el prefijo entero
	 * tiene que estar. Los ocho endpoints publicos de identidad no traen principal y pasarian
	 * igual, pero los otros dos si lo traen y <b>se romperian</b>:
	 * {@code POST /api/v1/auth/context} se llama con un token {@code pre_context} —que por
	 * definicion no lleva organizacion— y este filtro lo cortaria con
	 * {@code 403 missing-tenant-context} justamente en el request con el que la persona iba a
	 * elegir su contexto. Es el mismo bucle que la excepcion de {@code /api/v1/me/contexts}
	 * evita, una vuelta mas adelante. {@code DELETE /api/v1/auth/sessions} tiene el mismo
	 * problema: echarse a uno mismo de todos los dispositivos no puede depender de haber
	 * elegido donde trabajar.
	 *
	 * <p><b>{@code /api/v1/servicios} ya no esta aca (V143, ADR-0025).</b> Hasta el 09/11/2026 el
	 * catalogo de servicios era global puro y se exceptuaba. Desde que un centro tiene servicios
	 * propios, la respuesta depende de la organizacion del contexto y el contexto tiene que salir de
	 * este filtro. El rol de plataforma no pierde nada: este filtro ya lo deja pasar sin contexto.
	 *
	 * <p>Exceptuar del CONTEXTO no es exceptuar de la AUTENTICACION: estos endpoints siguen
	 * exigiendo un principal, porque no estan en la lista publica de {@code SecurityConfig}.
	 */
	private static final List<String> PREFIJOS_EXCEPTUADOS = List.of(
			"/actuator",
			"/v3/api-docs",
			"/swagger-ui",
			"/api/v1/auth",
			// 28/11/2026, tramo B: la compra directa y su estado son publicos y no son de ningun tenant.
			"/api/v1/public/compras",
			// 09/12/2026: disponibilidad de un slug para la landing. Publica y de ningun tenant.
			"/api/v1/public/slugs");

	/** Metodos sin efecto de escritura: siempre permitidos con la suscripcion suspendida. */
	private static final List<String> METODOS_DE_LECTURA = List.of("GET", "HEAD", "OPTIONS", "TRACE");

	/**
	 * Las rutas que un centro {@code SIN_ACCESO} puede usar para pagar: {@code cotizacion},
	 * {@code pagos}, {@code pagos/{uuid}} y {@code debito-automatico} (01/12/2026). Grupos: orgId, recurso, intento.
	 */
	private static final Pattern RUTA_DE_PAGO = Pattern.compile(
			"^/api/v1/organizations/(\\d{1,18})/subscription/(cotizacion|pagos|debito-automatico)"
					+ "(/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})?$");

	/**
	 * Este filtro es de seguridad y no puede depender de que Jackson este configurado de una
	 * forma u otra en el contexto: se serializa un mapa plano con la forma exacta de RFC 7807.
	 * Un {@code ObjectMapper} inyectado con un mixin distinto cambiaria el cuerpo del error, y
	 * el frontend ramifica por {@code type}.
	 */
	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private final MembershipDirectory membershipDirectory;
	private final TenantContextHolder tenantContextHolder;
	private final Clock clock;

	public TenantContextFilter(
			MembershipDirectory membershipDirectory,
			TenantContextHolder tenantContextHolder,
			Clock clock) {
		this.membershipDirectory = membershipDirectory;
		this.tenantContextHolder = tenantContextHolder;
		this.clock = clock;
	}

	/**
	 * Las rutas exceptuadas no llegan siquiera a consultar la base.
	 *
	 * <p>No es una optimizacion: es la garantia de que el health check, la documentacion y el
	 * endpoint de seleccion de contexto siguen respondiendo aunque la base este caida o el
	 * usuario no tenga ninguna membership.
	 */
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// Con subdominios, las rutas exceptuadas de CONTEXTO no quedan exceptuadas del HOST: elegir
		// contexto o listar contextos desde el subdominio de otro centro es justo lo que hay que cortar.
		return esRutaExceptuada(rutaDe(request)) && !controlaHost(request);
	}

	/**
	 * Si al request le aplica el control de host (09/12/2026, docs/diseno/multitenant-subdominios.md
	 * §3.5): subdominios prendidos y cualquier ruta salvo {@code /actuator}, que es infraestructura y
	 * entra por {@code localhost}.
	 */
	private boolean controlaHost(HttpServletRequest request) {
		if (!HostDelPedidoHttp.de(request).subdominios()) {
			return false;
		}
		String ruta = rutaDe(request);
		return !(ruta.equals("/actuator") || ruta.startsWith("/actuator/"));
	}

	/**
	 * La cuenta del token frente al host del request. Sin la base: el tenant del host ya lo resolvio
	 * {@code HostDelPedidoFilter} y la organizacion del token es un claim.
	 *
	 * <ul>
	 *   <li>Raiz: solo la plataforma. Cualquier otra cuenta, 403 {@code wrong-tenant-host}: su lugar
	 *       es el subdominio de su centro.</li>
	 *   <li>Subdominio del tenant X: un token de otra organizacion es 404, igual que todo cross-tenant.
	 *       Un token {@code pre_context} pasa: tiene que poder elegir sede, y eso tambien lo acota el
	 *       host (identity y {@code /me/contexts}).</li>
	 * </ul>
	 *
	 * @return {@code true} si ya respondio y la cadena no sigue
	 */
	private boolean rechazadoPorHost(
			HttpServletRequest request, HttpServletResponse response, AuthenticatedPrincipal principal)
			throws IOException {
		if (principal == null || !controlaHost(request)) {
			return false;
		}
		HostDelPedido host = HostDelPedidoHttp.de(request);
		if (host.esRaiz() && !principal.platformAdmin()) {
			log.debug("Cuenta de centro en el dominio raiz: account={}", principal.accountId());
			ProblemaEnFiltro.hostIncorrecto(request, response);
			return true;
		}
		Long organizacion = principal.organizationId();
		if (organizacion != null && !host.admiteOrganizacion(organizacion)) {
			log.debug("Token de otra organizacion en el subdominio de {}: account={} org={}",
					host.slug(), principal.accountId(), organizacion);
			responderNoEncontrado(request, response);
			return true;
		}
		return false;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {

		AuthenticatedPrincipal principal = principalAutenticado();

		if (rechazadoPorHost(request, response, principal)) {
			return;
		}
		if (esRutaExceptuada(rutaDe(request))) {
			// Llego hasta aca solo por el control de host; el contexto no se le exige.
			filterChain.doFilter(request, response);
			return;
		}

		// Sin principal no hay nada que resolver. Responder 401 aca seria usurpar el trabajo
		// del punto de entrada de autenticacion, que llega en 01.02: hoy la cadena es
		// permisiva y quien no esta autenticado simplemente no obtiene contexto. El codigo de
		// negocio que necesite tenant fallara ruidosamente en TenantContextHolder.require().
		if (principal == null) {
			filterChain.doFilter(request, response);
			return;
		}

		// Un PLATFORM_ADMIN opera por encima de los tenants y no tiene por que ser miembro de
		// ninguna organizacion: exigirle contexto haria imposible el alta de organizaciones.
		// No se le publica contexto —no lo tiene— y no se consulta la base. Que puede hacer
		// exactamente lo decide la evaluacion de permisos de 01.03.
		if (principal.platformAdmin()) {
			filterChain.doFilter(request, response);
			return;
		}

		Long organizationId = principal.organizationId();
		Long consultorioId = principal.consultorioId();
		if (organizationId == null || consultorioId == null) {
			responderProblema(request, response, HttpStatus.FORBIDDEN, MISSING_TENANT_CONTEXT,
					"Contexto de trabajo no seleccionado",
					"Esta autenticado pero no selecciono un contexto de trabajo. "
							+ "Elija organizacion y consultorio para continuar.");
			return;
		}

		Instant ahora = clock.instant();
		Optional<TenantMembership> resuelta;
		try {
			resuelta = membershipDirectory.resolveMembership(
					principal.accountId(), organizationId, consultorioId, ahora);
		} catch (RuntimeException falla) {
			// 503 si la base no responde, nunca un 401 por el despacho a /error (FallaEnFiltro).
			FallaEnFiltro.responder(request, response, falla);
			return;
		}

		if (resuelta.isEmpty()) {
			// Membership inexistente, dada de baja o vencida; consultorio inexistente o de otra
			// organizacion. Todos los casos responden igual: para quien no tiene acceso, el
			// recurso no existe.
			log.debug("Contexto rechazado por no accesible: account={} org={} consultorio={}",
					principal.accountId(), organizationId, consultorioId);
			responderNoEncontrado(request, response);
			return;
		}

		TenantMembership membership = resuelta.get();

		if (!membership.operationalStatus().allowsContextUsage()
				&& !esPagoSinAcceso(membership.operationalStatus(), organizationId, request)) {
			// CANCELADA, BAJA o SIN_ACCESO: el contexto de esa organizacion no puede usarse. Tampoco
			// se distingue de "no existe", por el mismo motivo que arriba. La unica salvedad es
			// pagar estando SIN_ACCESO (esPagoSinAcceso).
			log.debug("Contexto rechazado por estado operativo {}: org={}",
					membership.operationalStatus(), organizationId);
			responderNoEncontrado(request, response);
			return;
		}

		if (!membership.operationalStatus().allowsBusinessMutations()
				&& esMutacionDeNegocio(request)) {
			responderProblema(request, response, HttpStatus.CONFLICT, SUBSCRIPTION_SUSPENDED,
					"Suscripcion suspendida",
					"La suscripcion de la organizacion esta suspendida: se permiten lecturas y "
							+ "administracion, no mutaciones de negocio.");
			return;
		}

		RequestTenantContext context = new RequestTenantContext(
				principal.accountId(),
				organizationId,
				consultorioId,
				membership.roleCode(),
				membership.operationalStatus());

		tenantContextHolder.set(context);
		// G-4: el contexto tambien va al MDC, asi cada linea de log del request dice de que
		// organizacion y sede es. Son ids tecnicos, no datos de salud. La cuenta NO va: no hace
		// falta para operar el log y, junto con la hora, identifica a una persona.
		MDC.put(ClavesDeMdc.ORGANIZATION_ID, String.valueOf(organizationId));
		MDC.put(ClavesDeMdc.CONSULTORIO_ID, String.valueOf(consultorioId));
		try {
			filterChain.doFilter(request, response);
		} finally {
			// Innegociable: los hilos del contenedor se reutilizan. Un contexto que sobrevive
			// al request se lo lleva puesto el proximo usuario que caiga en ese hilo. Vale igual
			// para el MDC: un tenant que sobrevive aparece en el log del request de otro.
			tenantContextHolder.clear();
			MDC.remove(ClavesDeMdc.ORGANIZATION_ID);
			MDC.remove(ClavesDeMdc.CONSULTORIO_ID);
		}
	}

	/**
	 * Extrae el principal de AKINE del {@code SecurityContext}, si lo hay.
	 *
	 * <p>Devuelve {@code null} para el token anonimo de Spring Security, cuyo principal es un
	 * {@code String}. Se comprueba por tipo y no por "esta autenticado": lo unico que sirve es
	 * un principal que sepa responder {@code accountId()}.
	 */
	private AuthenticatedPrincipal principalAutenticado() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !authentication.isAuthenticated()) {
			return null;
		}
		Object principal = authentication.getPrincipal();
		return principal instanceof AuthenticatedPrincipal akine ? akine : null;
	}

	/**
	 * Ruta del request <b>en la misma forma en que la ve el enrutamiento</b>.
	 *
	 * <p>Hasta AKINE-07.07 esto comparaba {@code getRequestURI()}, o sea la URI cruda: sin
	 * decodificar y con el contenido de los parametros de path adentro. Era el ultimo
	 * {@code getRequestURI()} de {@code src/main/java}; los otros tres —{@code ProblemResponses},
	 * {@code RateLimitFilter} y el filtro de {@code Origin}— ya habian migrado a
	 * {@link RequestPaths}, y el javadoc de esa clase documenta el bug medido que costo la
	 * migracion: {@code POST /api/v1/auth/%6cogin} se enruta al login y se saltea cualquier
	 * filtro que compare la cadena cruda.
	 *
	 * <p><b>Aca la direccion de fallo era la segura</b> —una ruta codificada no matchea
	 * {@code PREFIJOS_EXCEPTUADOS}, asi que el filtro se aplicaba de mas y nunca de menos—, y por
	 * eso no era una fuga. Se unifica igual por dos razones: la garantia dependia de
	 * {@code StrictHttpFirewall} y no de este filtro, y cuatro copias del mismo calculo divergen
	 * en la primera correccion que alguien haga en una sola de ellas — que es exactamente como
	 * nacio el bug de {@code %6c}.
	 *
	 * <p>Arregla ademas un 500 latente: {@code responderProblema} hace
	 * {@code URI.create(rutaDe(request))}, y una URI cruda con un caracter ilegal lanzaba
	 * {@code IllegalArgumentException} <b>dentro del filtro</b>, fuera del alcance del advice,
	 * convirtiendo un 403 o un 404 en un 500. {@code getPathWithinApplication} devuelve la ruta
	 * ya decodificada y normalizada, y de paso resuelve sola el context path.
	 */
	private String rutaDe(HttpServletRequest request) {
		return RequestPaths.de(request);
	}

	private boolean esRutaExceptuada(String ruta) {
		if (RUTAS_EXACTAS_EXCEPTUADAS.contains(ruta)) {
			return true;
		}
		// Prefijo con frontera: "/actuator" y "/actuator/health" estan exceptuados,
		// "/actuatorfalso" no. Sin la frontera, un endpoint de negocio que empezara igual
		// quedaria sin resolucion de tenant, que es exactamente el agujero a evitar.
		return PREFIJOS_EXCEPTUADOS.stream()
				.anyMatch(prefijo -> ruta.equals(prefijo) || ruta.startsWith(prefijo + "/"));
	}

	/**
	 * Pagar con el centro cerrado por falta de pago (27/11/2026, docs/diseno/AKINE-pago-mercadopago.md
	 * §7). Un centro {@code SIN_ACCESO} no abre su contexto, salvo para las cuatro operaciones con
	 * que se sale de ese estado: cotizar, crear el pago, listarlos y ver uno. La excepcion es
	 * deliberadamente angosta:
	 *
	 * <ul>
	 *   <li>solo {@code SIN_ACCESO}: CANCELADA y BAJA siguen cerradas del todo;</li>
	 *   <li>solo esas rutas y metodos, por expresion anclada (sin prefijos ni comodines), y con el
	 *       {@code orgId} de la ruta igual al del contexto del token;</li>
	 *   <li>el permiso lo sigue exigiendo el controller ({@code tenant:update}, el ORG_ADMIN): el
	 *       filtro solo deja pasar, no autoriza.</li>
	 * </ul>
	 */
	private boolean esPagoSinAcceso(
			TenantOperationalStatus estado, long organizationId, HttpServletRequest request) {
		if (estado != TenantOperationalStatus.SIN_ACCESO) {
			return false;
		}
		String metodo = request.getMethod().toUpperCase(java.util.Locale.ROOT);
		Matcher ruta = RUTA_DE_PAGO.matcher(rutaDe(request));
		if (!ruta.matches() || Long.parseLong(ruta.group(1)) != organizationId) {
			return false;
		}
		boolean pagos = "pagos".equals(ruta.group(2));
		boolean conIntento = ruta.group(3) != null;
		if (!pagos && conIntento) {
			return false;
		}
		// GET de todas; POST para crear el pago o activar el debito automatico (es otra forma de pagar).
		boolean debito = "debito-automatico".equals(ruta.group(2));
		return "GET".equals(metodo) || ("POST".equals(metodo) && (pagos || debito) && !conIntento);
	}

	/**
	 * Distingue mutacion de negocio de lo que sigue permitido con la suscripcion suspendida.
	 *
	 * <p>El filtro no puede saber si un endpoint es "de negocio" o "de administracion" mirando
	 * la firma, asi que la regla es gruesa y explicita: metodo de lectura -> permitido; y las
	 * rutas de administracion de la suscripcion quedan escritas aca, porque son justamente las
	 * que hacen falta para SALIR de la suspension. Sin esta excepcion, suspender una
	 * organizacion la dejaria imposible de reactivar: la suspension se volveria terminal de
	 * hecho, que es lo contrario de lo que dice RN-M01-002.
	 *
	 * <p>Cuando 01.03 traiga la evaluacion fina de permisos, esta heuristica se reemplaza por
	 * una marca explicita del endpoint.
	 */
	private boolean esMutacionDeNegocio(HttpServletRequest request) {
		if (METODOS_DE_LECTURA.contains(request.getMethod().toUpperCase(java.util.Locale.ROOT))) {
			return false;
		}
		String ruta = rutaDe(request);
		boolean administracionDeSuscripcion =
				ruta.startsWith("/api/v1/organizations/") && ruta.contains("/subscription");
		return !administracionDeSuscripcion;
	}

	private void responderNoEncontrado(HttpServletRequest request, HttpServletResponse response)
			throws IOException {
		responderProblema(request, response, HttpStatus.NOT_FOUND, NOT_FOUND,
				"Recurso no encontrado",
				"El recurso solicitado no existe o no esta disponible.");
	}

	/**
	 * Escribe un ProblemDetail RFC 7807 directamente en la respuesta.
	 *
	 * <p>No lo puede hacer {@code GlobalExceptionHandler}: un filtro corre fuera del
	 * {@code DispatcherServlet} y las excepciones que lance ahi no pasan por el
	 * {@code @RestControllerAdvice}. Por eso se respeta su convencion a mano: mismos
	 * {@code type} bajo {@code https://akine.app/problems/}, mismo content type, y nunca
	 * detalles internos en el cuerpo.
	 */
	private void responderProblema(
			HttpServletRequest request,
			HttpServletResponse response,
			HttpStatus status,
			URI type,
			String title,
			String detail) throws IOException {

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setType(type);
		problem.setInstance(URI.create(rutaDe(request)));

		Map<String, Object> cuerpo = new LinkedHashMap<>();
		cuerpo.put("type", problem.getType().toString());
		cuerpo.put("title", problem.getTitle());
		cuerpo.put("status", problem.getStatus());
		cuerpo.put("detail", problem.getDetail());
		cuerpo.put("instance", problem.getInstance().toString());

		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write(JSON.writeValueAsString(cuerpo));
		response.getWriter().flush();
	}
}
