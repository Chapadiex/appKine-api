package com.akine.organization.application;

import com.akine.organization.domain.Membership;
import com.akine.organization.domain.MembershipGrant;
import com.akine.organization.domain.MembershipSelection;
import com.akine.organization.domain.PlantillaDePermisos;
import com.akine.organization.domain.PermissionCode;
import com.akine.organization.domain.PermissionScope;
import com.akine.organization.domain.RoleCode;
import com.akine.organization.domain.RolePermissions;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.PermissionDeniedException;
import com.akine.organization.domain.port.MembershipGrantRepositoryPort;
import com.akine.organization.domain.port.MembershipRepositoryPort;
import com.akine.organization.domain.port.PlatformRoleRepositoryPort;
import com.akine.organization.domain.port.RolPlantillaRepositoryPort;
import com.akine.organization.domain.port.SupportAccessRepositoryPort;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * El evaluador de la matriz de permisos. Reemplaza a la autorizacion gruesa e interina de
 * AKINE-01.01/01.02.
 *
 * <h2>Por que vive en {@code organization}</h2>
 *
 * <p>Es el unico modulo que cumple las tres condiciones a la vez: es dueño de los datos que la
 * evaluacion necesita ({@code membership}, {@code membership_grant}, {@code platform_role},
 * {@code support_access}, {@code consultorio}), es dueño de la semantica ({@code RoleCode} y
 * {@code RolePermissions} viven en su dominio, y la matriz es el catalogo de ese enum) y no
 * cierra ningun ciclo.
 *
 * <p>Un modulo {@code authorization} aparte no funcionaria: necesitaria leer {@code membership}
 * —{@code authorization -> organization.spi}— y {@code organization} necesitaria autorizar sus
 * propios endpoints —{@code organization -> authorization.spi}—. Ciclo. La unica salida seria
 * que el evaluador recibiera la membership por parametro, con lo que la regla "revalidar contra
 * la base" quedaria delegada a cada llamador: exactamente lo que se quiere evitar.
 *
 * <h2>El algoritmo, y las tres decisiones que lo definen</h2>
 *
 * <p><b>1. Cual es la membership que gobierna.</b> No se unen los permisos de todas las
 * memberships del actor: se elige UNA con {@link MembershipSelection} y se decide con ella.
 * Para una decision sobre una sede gana la mas especifica; para una decision sobre la
 * organizacion entera hace falta una membership de alcance organizacion. Los dos criterios son
 * fail-closed y ya estaban centralizados desde V10; esta etapa los usa, no los reescribe.
 * Unir permisos habria dado el efecto contrario: alguien con una membership de {@code
 * PROFESIONAL} en una sede y otra de {@code ORG_ADMIN} en la organizacion administraria esa
 * sede pese a que la fila especifica existe justamente para decir otra cosa.
 *
 * <p><b>2. El alcance se verifica aparte del permiso.</b> Tener {@code colaborador:manage} y
 * tenerlo SOBRE ESTE recurso son dos preguntas. La segunda es la que impide que un
 * {@code CONSULTORIO_ADMIN} toque colaboradores de otra sede.
 *
 * <p><b>3. {@code PLATFORM_ADMIN} y el acceso de soporte.</b> La matriz seccion 6 le da
 * "Global" a las acciones administrativas del tenant (su contrato: alta, plan, suscripcion,
 * colaboradores) y "Soporte"/"Restringido" a las que tocan datos de personas. Esta clase
 * respeta esa diferencia literalmente: los alcances {@code SOPORTE} y {@code RESTRINGIDO}
 * <b>exigen</b> un {@code support_access} vigente para esa organizacion; {@code GLOBAL} no.
 * Cuando un administrador de plataforma opera dentro de un tenant y ademas tiene un acceso de
 * soporte vigente, la decision vuelve con {@code viaSupportAccess = true} y el llamador debe
 * registrar {@code SUPPORT_ACCESS_USED} — la matriz seccion 7 exige auditar CADA operacion
 * amparada, no solo el otorgamiento.
 *
 * <h2>Dos garantias que no se negocian</h2>
 *
 * <p><b>Sin cache.</b> Cada pedido lee la base. La ventana de revocacion es cero: una
 * membership revocada deja de habilitar en el pedido siguiente. Lo unico que se reutiliza es la
 * lectura que el filtro de contexto hizo <b>en el mismo pedido</b> ({@link LecturasDeAcceso}), y
 * nunca dentro de una transaccion de escritura: la mutacion que evalua <b>dentro</b> de su
 * transaccion, despues de tomar el bloqueo del tenant, sigue leyendo la base en ese momento.
 * <b>Limite:</b> las mutaciones que evaluan <b>antes</b> de abrir su transaccion de negocio (las de
 * #91, p. ej. {@code CobroService.registrar} con {@code exigirGestion}) deciden con lo leido por el
 * filtro del mismo pedido: una ventana de milisegundos, apenas mayor que antes, que nunca cruza al
 * pedido siguiente. Una cache entre pedidos seria un ADR nuevo (igual que dice hoy el javadoc de
 * {@code MembershipDirectory}).
 *
 * <p><b>Se evalua dentro de la transaccion de negocio.</b> Las anotaciones de aca son
 * {@code readOnly} y se unen a la transaccion del llamador cuando la hay; no abren una propia
 * ni la fuerzan. Para las mutaciones que ademas tocan memberships, el llamador evalua DESPUES
 * de tomar el bloqueo del tenant, y ahi la ventana entre "tenia permiso" y "commiteo" es cero.
 */
@Service
public class PermissionEvaluatorService implements PermissionEvaluator, PermissionGuard {

	private static final Logger log = LoggerFactory.getLogger(PermissionEvaluatorService.class);

	private final MembershipRepositoryPort membershipRepository;
	private final MembershipGrantRepositoryPort grantRepository;
	private final PlatformRoleRepositoryPort platformRoleRepository;
	private final SupportAccessRepositoryPort supportAccessRepository;
	private final PermissionDenialAuditor denialAuditor;
	private final RolPlantillaRepositoryPort plantillaRepository;

	public PermissionEvaluatorService(
			MembershipRepositoryPort membershipRepository,
			MembershipGrantRepositoryPort grantRepository,
			PlatformRoleRepositoryPort platformRoleRepository,
			SupportAccessRepositoryPort supportAccessRepository,
			PermissionDenialAuditor denialAuditor,
			RolPlantillaRepositoryPort plantillaRepository) {
		this.membershipRepository = membershipRepository;
		this.grantRepository = grantRepository;
		this.platformRoleRepository = platformRoleRepository;
		this.supportAccessRepository = supportAccessRepository;
		this.denialAuditor = denialAuditor;
		this.plantillaRepository = plantillaRepository;
	}

	// =================================================================================
	// PermissionEvaluator
	// =================================================================================

	/**
	 * {@inheritDoc}
	 *
	 * <p>Un codigo de permiso desconocido <b>deniega</b> en vez de lanzar. Es una decision de
	 * seguridad, no de comodidad: un evaluador que explota ante un codigo mal escrito convierte
	 * un error de tipeo en un 500, y un evaluador que ante la duda concede es un agujero. Ante
	 * la duda, cerrado.
	 */
	@Override
	@Transactional(readOnly = true)
	public PermissionDecision evaluate(PermissionQuery query) {
		Optional<PermissionCode> permiso = PermissionCode.desde(query.permissionCode());
		if (permiso.isEmpty()) {
			log.warn("Permiso desconocido en una evaluacion: code={}", query.permissionCode());
			return PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
		}
		return evaluar(query, permiso.get());
	}

	@Override
	@Transactional(readOnly = true)
	public Set<String> effectivePermissions(long accountId, long organizationId, Long consultorioId) {
		Instant ahora = Instant.now();
		Set<String> efectivos = new LinkedHashSet<>();

		if (isPlatformAdmin(accountId, ahora)) {
			// Dentro de una organizacion la plataforma no tiene ningun permiso (01/12/2026,
			// decision del usuario): ver evaluarComoPlataforma.
			return Set.of();
		}

		Optional<Membership> gobernante = membershipGobernante(accountId, organizationId, consultorioId, ahora);
		if (gobernante.isEmpty()) {
			// Sin membership vigente que cubra el contexto no hay ningun permiso. El selector
			// del frontend interpreta el conjunto vacio como "elegi otro contexto", no como un
			// error.
			return Set.of();
		}

		Membership membership = gobernante.get();
		baseDe(membership).forEach((codigo, alcance) -> {
			if (alcance != PermissionScope.RESTRINGIDO) {
				efectivos.add(codigo.code());
			}
		});
		grantsVigentes(membership, ahora).forEach(g -> efectivos.add(g.getPermissionCode().code()));
		return Set.copyOf(efectivos);
	}

	@Override
	@Transactional(readOnly = true)
	public Set<String> ownScopedPermissions(long accountId, long organizationId, Long consultorioId) {
		Instant ahora = Instant.now();
		if (isPlatformAdmin(accountId, ahora)) {
			return Set.of();
		}
		Optional<Membership> gobernante = membershipGobernante(accountId, organizationId, consultorioId, ahora);
		if (gobernante.isEmpty()) {
			return Set.of();
		}
		Membership membership = gobernante.get();
		Set<PermissionCode> ampliadosPorGrant = EnumSet.noneOf(PermissionCode.class);
		grantsVigentes(membership, ahora).forEach(g -> ampliadosPorGrant.add(g.getPermissionCode()));

		Set<String> propios = new LinkedHashSet<>();
		baseDe(membership).forEach((codigo, alcance) -> {
			if (alcance == PermissionScope.ACTIVIDAD_PROPIA && !ampliadosPorGrant.contains(codigo)) {
				propios.add(codigo.code());
			}
		});
		return Set.copyOf(propios);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>Se decide cada permiso con el mismo algoritmo que autoriza ({@link #evaluar}) y no con una
	 * regla aparte: asi la lista no puede contradecir al 403 de la pantalla. Las lecturas son las del
	 * pedido ({@link LecturasDeAcceso}), asi que cada permiso no vuelve a leer la base.
	 */
	@Override
	@Transactional(readOnly = true)
	public Set<String> organizationScopedPermissions(long accountId, long organizationId, Long consultorioId) {
		Instant ahora = Instant.now();
		Set<String> deTodoElCentro = new LinkedHashSet<>();
		for (String codigo : effectivePermissions(accountId, organizationId, consultorioId)) {
			if (evaluate(new PermissionQuery(accountId, codigo, organizationId, null, null, ahora)).granted()) {
				deTodoElCentro.add(codigo);
			}
		}
		return Set.copyOf(deTodoElCentro);
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isPlatformAdmin(long accountId, Instant at) {
		return LecturasDeAcceso.rolesDePlataforma(platformRoleRepository, accountId).stream()
				.anyMatch(rol -> rol.isValidAt(at));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean hasSupportAccess(long accountId, long organizationId, Instant at) {
		return supportAccessRepository
				.findAllByOrganizationIdAndAccountIdAndActiveTrue(organizationId, accountId).stream()
				.anyMatch(acceso -> acceso.isValidAt(at));
	}

	// =================================================================================
	// PermissionGuard
	// =================================================================================

	/**
	 * {@inheritDoc}
	 *
	 * <p>El mapeo del rechazo a una excepcion —y por lo tanto a un codigo HTTP— ocurre <b>aca y
	 * solo aca</b>. Si cada llamador tradujera su propio {@link DenialKind}, la regla
	 * "cross-tenant es 404" duraria hasta el tercer controller.
	 *
	 * <p><b>El rechazo por permiso se audita en una transaccion separada.</b> Escribirlo en la
	 * transaccion en curso y despues lanzar haria rollback de la propia fila de auditoria: la
	 * mutacion no ocurriria —correcto— y el rechazo tampoco quedaria registrado —incorrecto—.
	 * Es el mismo caso, y la misma solucion, que {@code PlanLimitRejectionAuditor}.
	 *
	 * <p>El rechazo por ALCANCE no se audita en la tabla, a proposito: registrarlo construiria
	 * dentro de {@code audit_event} el mismo padron de existencia de tenants ajenos que el 404
	 * uniforme existe para no entregar. Va al log, correlacionado por {@code traceId}.
	 */
	@Override
	@Transactional(readOnly = true)
	public PermissionDecision requirePermission(PermissionQuery query) {
		PermissionDecision decision = evaluate(query);
		if (decision.granted()) {
			return decision;
		}

		switch (decision.denial()) {
			case NO_CONTEXT -> {
				log.info("Operacion sin contexto de tenant: accountId={} permiso={}",
						query.accountId(), query.permissionCode());
				throw new AccessDeniedException(
						"La operacion requiere un contexto de trabajo activo");
			}
			case OUT_OF_SCOPE -> {
				log.info("Recurso fuera del alcance del actor: accountId={} organizationId={} permiso={}",
						query.accountId(), query.organizationId(), query.permissionCode());
				throw new OrganizationNotFoundException(query.organizationId());
			}
			default -> {
				log.info("Permiso denegado: accountId={} organizationId={} permiso={} motivo={}",
						query.accountId(), query.organizationId(), query.permissionCode(),
						decision.denial());
				denialAuditor.recordDenial(query, decision.denial());
				throw new PermissionDeniedException(
						query.permissionCode(), query.accountId(), query.organizationId());
			}
		}
	}

	// =================================================================================
	// El algoritmo
	// =================================================================================

	private PermissionDecision evaluar(PermissionQuery query, PermissionCode permiso) {
		Instant at = query.at();

		if (isPlatformAdmin(query.accountId(), at)) {
			return evaluarComoPlataforma(query, permiso, at);
		}

		Long organizationId = query.organizationId();
		if (organizationId == null) {
			// Autenticado pero sin haber elegido donde trabaja. Es 403 y jamas 401: el
			// interceptor del frontend borra el token ante cualquier 401 y el usuario entra en
			// un bucle de login del que no sale.
			return PermissionDecision.rechazada(DenialKind.NO_CONTEXT);
		}

		List<Membership> memberships = LecturasDeAcceso.memberships(
				membershipRepository, organizationId, query.accountId());
		boolean esMiembro = memberships.stream().anyMatch(m -> m.isValidAt(at));
		if (!esMiembro) {
			// No pertenece a la organizacion: para el, el recurso no existe. 404.
			return PermissionDecision.rechazada(DenialKind.OUT_OF_SCOPE);
		}

		if (!objetivoAlcanzable(query, at)) {
			// La matriz decide QUE puede hacer el actor; la membership del objetivo sigue
			// decidiendo SOBRE QUIEN (ADR-0019). Una cuenta de otra organizacion se responde
			// como inexistente, nunca como prohibida.
			return PermissionDecision.rechazada(DenialKind.OUT_OF_SCOPE);
		}

		Optional<Membership> gobernante =
				elegirGobernante(memberships, query.consultorioId(), at);
		if (gobernante.isEmpty() && query.consultorioId() == null) {
			gobernante = sedeConPermisoDeTodoElCentro(memberships, permiso, at);
		}
		if (gobernante.isEmpty()) {
			// Es miembro de la organizacion pero ninguna de sus memberships gobierna este
			// alcance —por ejemplo, un CONSULTORIO_ADMIN decidiendo sobre el tenant entero—.
			// El recurso existe para el, asi que 403 y no 404.
			return PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
		}

		Membership membership = gobernante.get();
		Optional<PermissionScope> base = Optional.ofNullable(baseDe(membership).get(permiso));

		if (base.isPresent()) {
			PermissionScope alcance = base.get();
			if (alcance == PermissionScope.RESTRINGIDO || alcance == PermissionScope.SOPORTE) {
				// Solo PLATFORM_ADMIN tiene celdas asi en la matriz, y ya se resolvio arriba.
				// Llegar aca significaria que alguien le agrego una a un rol de tenant sin
				// definir como se otorga: fail-closed.
				return PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
			}
			if (alcanceCubre(alcance, membership, query.consultorioId())) {
				// Agenda de profesionales: ACTIVIDAD_PROPIA es el alcance mas angosto que concede.
				// Si un grant del mismo codigo cubre el recurso, gana el grant: quien tiene las dos
				// cosas tiene la mas amplia, no la que aparece primero.
				if (alcance == PermissionScope.ACTIVIDAD_PROPIA) {
					Optional<PermissionScope> porGrant = alcancePorGrant(membership, permiso, query.consultorioId(), at);
					if (porGrant.isPresent()) {
						return PermissionDecision.concedida(porGrant.get().name(), false);
					}
				}
				return PermissionDecision.concedida(alcance.name(), false);
			}
		}

		return alcancePorGrant(membership, permiso, query.consultorioId(), at)
				.map(alcance -> PermissionDecision.concedida(alcance.name(), false))
				.orElseGet(() -> PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
	}

	/**
	 * El alcance con el que un grant vigente concede el permiso sobre el recurso, si lo concede.
	 *
	 * <p>El grant esta atado a la membership, asi que hereda su alcance: un grant sobre una
	 * membership de sede no puede habilitar mas alla de esa sede.
	 */
	private Optional<PermissionScope> alcancePorGrant(
			Membership membership, PermissionCode permiso, Long consultorioId, Instant at) {

		boolean porGrant = grantsVigentes(membership, at).stream()
				.anyMatch(g -> g.getPermissionCode() == permiso);
		if (!porGrant) {
			return Optional.empty();
		}
		PermissionScope alcanceDelGrant = membership.isOrganizationScoped()
				? PermissionScope.ORGANIZACION
				: PermissionScope.CONSULTORIO;
		return alcanceCubre(alcanceDelGrant, membership, consultorioId)
				? Optional.of(alcanceDelGrant)
				: Optional.empty();
	}

	/**
	 * Decision para un administrador de plataforma.
	 *
	 * <p><b>Desde el 01/12/2026 la plataforma no tiene permisos dentro de ninguna organizacion</b>
	 * (decision del usuario): lo que sigue describe el modelo anterior, que ya no rige con
	 * {@code organizationId}. Sin organizacion solo concede los {@code GLOBAL} (catalogo comun).
	 *
	 * <p>Tres caminos, y la diferencia entre ellos es la que la matriz seccion 6 establece:
	 * <ul>
	 *   <li><b>{@code GLOBAL}</b> —administrar el contrato del tenant, sus colaboradores, su
	 *       suscripcion— se concede. Si ademas hay un acceso de soporte vigente sobre ese
	 *       tenant, la decision lo informa para que el llamador registre
	 *       {@code SUPPORT_ACCESS_USED}.</li>
	 *   <li><b>{@code SOPORTE}</b> —los datos de personas del tenant— exige acceso de soporte
	 *       vigente. Sin el, se deniega.</li>
	 *   <li><b>{@code RESTRINGIDO}</b> —la auditoria clinica— exige acceso de soporte <b>y</b>
	 *       un permiso clinico explicito. Ese permiso no existe hasta F4, asi que en Fase 1
	 *       <b>siempre deniega</b>. Que denegue esta probado: documenta que falta por diseño y
	 *       no por descuido.</li>
	 * </ul>
	 */
	private PermissionDecision evaluarComoPlataforma(
			PermissionQuery query, PermissionCode permiso, Instant at) {

		Optional<PermissionScope> base =
				RolePermissions.baseScope(RoleCode.PLATFORM_ADMIN, permiso);
		if (base.isEmpty()) {
			return PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
		}

		// 01/12/2026, decision del usuario: desde la plataforma no se entra a ninguna parte de la
		// aplicacion de una organizacion ni de sus sedes, ni con acceso de soporte. Toda consulta
		// atada a una organizacion se responde como si no existiera (404, igual que cross-tenant).
		// Lo que la plataforma opera vive en /api/v1/platform y se autoriza por su rol; aca solo
		// queda lo que no es de ningun tenant: el catalogo comun.
		if (query.organizationId() != null) {
			return PermissionDecision.rechazada(DenialKind.OUT_OF_SCOPE);
		}
		return base.get() == PermissionScope.GLOBAL
				? PermissionDecision.concedida(PermissionScope.GLOBAL.name(), false)
				: PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
	}

	/**
	 * Elige la membership con la que se decide, usando los criterios ya centralizados en
	 * {@link MembershipSelection}.
	 *
	 * <p>No se reescriben aca ni se sustituyen por "gana la mas privilegiada": ver el javadoc de
	 * esa clase, donde queda registrado por que la aparicion de {@link RolePermissions} en esta
	 * etapa no cambio el criterio.
	 */
	private Optional<Membership> elegirGobernante(
			List<Membership> memberships, Long consultorioId, Instant at) {

		if (consultorioId != null) {
			return MembershipSelection.applicableAt(memberships, consultorioId, at);
		}
		return MembershipSelection.organizationScoped(memberships).filter(m -> m.isValidAt(at));
	}

	/**
	 * La membership de sede que puede decidir sobre el centro entero, solo para este permiso: la de
	 * un rol cuya plantilla del centro le concede un permiso "de todo el centro" (08/12/2026).
	 *
	 * <p><b>Por que no rompe la regla de "lo organizacional para lo organizacional".</b> Esa regla
	 * evita que una membership de sede escale al centro <i>en silencio</i>. Aca no hay nada
	 * silencioso: quien administra el centro marco el permiso en Permisos por rol, y la pantalla
	 * dice que lo marcado vale para todas las personas con ese rol, en todas las sedes. Sin esto,
	 * esos permisos se guardaban y no regian nunca (un profesional con "Ver los datos y la
	 * suscripcion del centro" seguia recibiendo 403 en la suscripcion).
	 *
	 * <p>Queda acotado a tres condiciones: rol con plantilla configurable, permiso de la lista
	 * {@link PlantillaDePermisos#esDeTodoElCentro} y concedido con alcance de organizacion por la
	 * plantilla vigente. Los grants de una membership de sede siguen sin pasar de su sede, y los
	 * roles sin plantilla (CONSULTORIO_ADMIN) siguen sin decidir sobre el centro.
	 */
	private Optional<Membership> sedeConPermisoDeTodoElCentro(
			List<Membership> memberships, PermissionCode permiso, Instant at) {

		if (!PlantillaDePermisos.esDeTodoElCentro(permiso)) {
			return Optional.empty();
		}
		return memberships.stream()
				.filter(m -> m.isValidAt(at))
				.filter(m -> PlantillaDePermisos.configurable(m.getRoleCode()))
				.filter(m -> baseDe(m).get(permiso) == PermissionScope.ORGANIZACION)
				.findFirst();
	}

	private Optional<Membership> membershipGobernante(
			long accountId, long organizationId, Long consultorioId, Instant at) {

		List<Membership> memberships =
				LecturasDeAcceso.memberships(membershipRepository, organizationId, accountId);
		return elegirGobernante(memberships, consultorioId, at);
	}

	/**
	 * Verifica que el alcance con el que se tiene el permiso cubra el recurso pedido.
	 *
	 * <p>Sin consultorio en la consulta, la decision es sobre la organizacion ENTERA y solo la
	 * cubre un alcance de organizacion o global. Con consultorio, un alcance de sede lo cubre
	 * unicamente si es SU sede: aceptar otra seria la escalada de privilegio que aparece sola en
	 * cuanto existan memberships por sede.
	 */
	private boolean alcanceCubre(
			PermissionScope alcance, Membership membership, Long consultorioIdPedido) {

		if (alcance.cubreLaOrganizacion()) {
			return true;
		}
		if (alcance != PermissionScope.CONSULTORIO && alcance != PermissionScope.ACTIVIDAD_PROPIA) {
			// OWN y CATALOGO no habilitan nada en Fase 1: sus acciones son de F3 en adelante.
			return false;
		}
		// ACTIVIDAD_PROPIA (G-1, DP-15) cubre la sede igual que CONSULTORIO: la diferencia no es
		// QUE sede alcanza sino QUE filas dentro de ella, y eso lo recorta quien lee el dato a
		// partir del `grantedByScope` de la decision.
		if (consultorioIdPedido == null) {
			return false;
		}
		return membership.covers(consultorioIdPedido);
	}

	/**
	 * Comprueba que la cuenta sobre la que se opera pertenezca a la organizacion del actor.
	 *
	 * <p>Es la mitad "sobre quien" de ADR-0019 y no se relaja: la matriz decide que puede hacer
	 * el actor, la membership del objetivo decide sobre quien. Una cuenta ajena se responde como
	 * inexistente.
	 */
	private boolean objetivoAlcanzable(PermissionQuery query, Instant at) {
		Long objetivo = query.targetAccountId();
		if (objetivo == null || objetivo == query.accountId()) {
			return true;
		}
		return LecturasDeAcceso.memberships(membershipRepository, query.organizationId(), objetivo)
				.stream()
				.anyMatch(m -> m.isValidAt(at));
	}

	/**
	 * Los permisos del rol de la membership en su centro: la base, con la plantilla que el centro
	 * haya guardado para ese rol (04/12/2026). Los roles sin plantilla no leen nada.
	 */
	private Map<PermissionCode, PermissionScope> baseDe(Membership membership) {
		RoleCode rol = membership.getRoleCode();
		if (!PlantillaDePermisos.configurable(rol)) {
			return RolePermissions.baseOf(rol);
		}
		return PlantillaDePermisos.aplicar(rol,
				LecturasDeAcceso.plantilla(plantillaRepository, membership.getOrganizationId(), rol));
	}

	private List<MembershipGrant> grantsVigentes(Membership membership, Instant at) {
		// G-5: un grant que el rol ACTUAL no admite no concede nada. Cubre las filas otorgadas
		// antes de que el alta validara el rol, y la membership que cambio de rol despues del
		// grant (un CONSULTORIO_ADMIN con hc:write que pasa a ADMINISTRATIVO).
		return LecturasDeAcceso.grants(grantRepository, membership.getId()).stream()
				.filter(g -> g.isValidAt(at))
				.filter(g -> RolePermissions.otorgableComoGrant(
						membership.getRoleCode(), g.getPermissionCode()))
				.toList();
	}
}
