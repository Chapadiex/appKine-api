package com.akine.encounter.application;

import com.akine.clinical.spi.ActividadDelCasoSnapshot;
import com.akine.clinical.spi.ActividadesDelCasoDirectory;
import com.akine.encounter.domain.ActividadEnmendada;
import com.akine.encounter.domain.FotoClinica;
import com.akine.encounter.domain.PermissionCodes;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.SesionActividad;
import com.akine.encounter.domain.ValorDeActividadEnSesion;
import com.akine.encounter.domain.exception.ActividadNoEsDelCasoDeLaSesionException;
import com.akine.encounter.domain.exception.ConsultorioNoAccesibleException;
import com.akine.encounter.domain.exception.SesionCerradaException;
import com.akine.encounter.domain.exception.SesionNotAccessibleException;
import com.akine.encounter.domain.port.SesionActividadRepositoryPort;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Los valores de 0 a 10 de las actividades del caso en una sesion (D4, V96).
 *
 * <p>Sigue a las mediciones: mismo permiso ({@code sesion:register} en la sede), misma propiedad
 * de la atencion (escribe quien la presta, o el reemplazo autorizado), y se escribe mientras la
 * sesion esta en BORRADOR. Cerrada, 409 {@code sesion-cerrada}: se corrige por enmienda, que deja
 * la foto en la version.
 *
 * <p><b>El PUT reemplaza la lista entera</b>: una actividad que no viene pierde su valor en esta
 * sesion. Solo se aceptan actividades del caso de la sesion; una sacada del caso solo si la
 * sesion ya tenia valor para ella (corregirlo no es agregar una actividad vieja).
 */
@Service
public class ActividadesDeSesionService {

	private static final Logger log = LoggerFactory.getLogger(ActividadesDeSesionService.class);

	static final String SESION_ACTIVIDADES_REGISTRADAS = "SESION_ACTIVIDADES_REGISTRADAS";

	private final SesionRepositoryPort sesiones;
	private final SesionActividadRepositoryPort valores;
	private final ActividadesDelCasoDirectory actividades;
	private final ConsultorioDirectory consultorios;
	private final ConsultorioMembershipDirectory memberships;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;

	@SuppressWarnings("java:S107")
	public ActividadesDeSesionService(
			SesionRepositoryPort sesiones,
			SesionActividadRepositoryPort valores,
			ActividadesDelCasoDirectory actividades,
			ConsultorioDirectory consultorios,
			ConsultorioMembershipDirectory memberships,
			PermissionGuard permissionGuard,
			AuditTrail auditTrail) {
		this.sesiones = sesiones;
		this.valores = valores;
		this.actividades = actividades;
		this.consultorios = consultorios;
		this.memberships = memberships;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
	}

	// =================================================================================
	// Escritura en BORRADOR
	// =================================================================================

	@Transactional
	public List<ActividadDeSesionView> registrar(
			OperatingActor actor, long consultorioId, long sesionId,
			List<ActividadEnmendada> deseadas) {

		long organizationId = exigirContexto(actor);
		Sesion sesion = sesionLegible(actor, organizationId, consultorioId, sesionId);
		sesion.exigirPropiedadDe(membershipDe(actor, organizationId, consultorioId),
				AutoriaDeLaAtencion.esAdministrador(memberships, organizationId, actor.accountId()));
		if (sesion.estaCerrada()) {
			throw new SesionCerradaException(sesion.getId());
		}

		Instant ahora = Instant.now();
		int escritas = aplicar(actor, sesion, deseadas, ahora);

		auditTrail.record(new AuditEntry(
				organizationId,
				consultorioId,
				actor.accountId(),
				SESION_ACTIVIDADES_REGISTRADAS,
				AuditEvents.ENTITY_SESION,
				sesionId,
				null,
				null,
				Map.of("casoId", String.valueOf(sesion.getCasoId()),
						"actividades", String.valueOf(deseadas.size()),
						"escritas", String.valueOf(escritas)),
				null,
				AuditEvents.correlationId(),
				ahora));
		return vistas(organizationId, sesion);
	}

	// =================================================================================
	// Enmienda de una sesion cerrada
	// =================================================================================

	/**
	 * Deja los valores como dice la enmienda. Corre dentro de la transaccion de
	 * {@code SesionService#enmendar}, que ya valido sede, permiso, propiedad y ventana.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void aplicarEnmienda(
			OperatingActor actor, Sesion sesion, List<ActividadEnmendada> deseadas, Instant ahora) {
		int escritas = aplicar(actor, sesion, deseadas, ahora);
		log.info("Actividades enmendadas: sesionId={} despues={} escritas={}",
				sesion.getId(), deseadas.size(), escritas);
	}

	/**
	 * Lo que la version fotografia: los valores vivos con el nombre actual de cada actividad. Se
	 * lee dentro de la transaccion de quien escribe, despues de sus escrituras.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public List<FotoClinica.Actividad> fotoDe(long organizationId, long sesionId, Long casoId) {
		List<SesionActividad> vivos = valores.listarDeSesion(organizationId, sesionId);
		if (vivos.isEmpty()) {
			return List.of();
		}
		Map<Long, ActividadDelCasoSnapshot> porId = delCaso(organizationId, casoId);
		return vivos.stream()
				.map(valor -> new FotoClinica.Actividad(valor, nombreDe(porId, valor.getActividadId())))
				.toList();
	}

	// =================================================================================
	// Lecturas
	// =================================================================================

	@Transactional(readOnly = true)
	public List<ActividadDeSesionView> listar(
			OperatingActor actor, long consultorioId, long sesionId) {
		long organizationId = exigirContexto(actor);
		Sesion sesion = sesionLegible(actor, organizationId, consultorioId, sesionId);
		return vistas(organizationId, sesion);
	}

	/** La serie de cada actividad del caso, para el calculo de la evolucion. Sin permisos. */
	@Transactional(readOnly = true)
	public List<ValorDeActividadEnSesion> serieDelCaso(long organizationId, long casoId) {
		return valores.serieDelCaso(organizationId, casoId);
	}

	// =================================================================================
	// Internos
	// =================================================================================

	private int aplicar(
			OperatingActor actor, Sesion sesion, List<ActividadEnmendada> deseadas, Instant ahora) {

		long organizationId = sesion.getOrganizationId();
		Map<Long, ActividadEnmendada> porActividad = new LinkedHashMap<>();
		for (ActividadEnmendada deseada : deseadas) {
			if (porActividad.put(deseada.actividadId(), deseada) != null) {
				throw new IllegalArgumentException(
						"La actividad " + deseada.actividadId() + " aparece dos veces");
			}
		}

		Map<Long, SesionActividad> existentes = valores.listarDeSesion(organizationId, sesion.getId())
				.stream()
				.collect(Collectors.toMap(SesionActividad::getActividadId, Function.identity(),
						(a, b) -> a, LinkedHashMap::new));

		Map<Long, ActividadDelCasoSnapshot> delCaso = porActividad.isEmpty()
				? Map.of()
				: delCaso(organizationId, sesion);
		for (Long actividadId : porActividad.keySet()) {
			ActividadDelCasoSnapshot actividad = delCaso.get(actividadId);
			boolean yaTeniaValor = existentes.containsKey(actividadId);
			if (actividad == null || (!actividad.viva() && !yaTeniaValor)) {
				throw new ActividadNoEsDelCasoDeLaSesionException(actividadId);
			}
		}

		existentes.forEach((actividadId, existente) -> {
			if (!porActividad.containsKey(actividadId)) {
				valores.delete(existente);
			}
		});

		int escritas = 0;
		for (ActividadEnmendada deseada : porActividad.values()) {
			SesionActividad existente = existentes.get(deseada.actividadId());
			if (existente == null) {
				valores.save(new SesionActividad(organizationId, sesion.getId(),
						deseada.actividadId(), deseada.valor(), ahora, actor.accountId()));
				escritas++;
			} else if (existente.actualizar(deseada.valor(), ahora, actor.accountId())) {
				valores.save(existente);
				escritas++;
			}
		}
		// Los valores NO se loguean: son contenido clinico.
		log.info("Actividades de la sesion: sesionId={} antes={} despues={} escritas={}",
				sesion.getId(), existentes.size(), porActividad.size(), escritas);
		return escritas;
	}

	private List<ActividadDeSesionView> vistas(long organizationId, Sesion sesion) {
		List<SesionActividad> vivos = valores.listarDeSesion(organizationId, sesion.getId());
		if (vivos.isEmpty()) {
			return List.of();
		}
		Map<Long, ActividadDelCasoSnapshot> porId = delCaso(organizationId, sesion);
		return vivos.stream()
				.map(valor -> {
					ActividadDelCasoSnapshot actividad = porId.get(valor.getActividadId());
					return new ActividadDeSesionView(
							valor.getActividadId(),
							actividad == null ? null : actividad.nombre(),
							actividad == null ? Integer.MAX_VALUE : actividad.orden(),
							valor.getValor(),
							valor.getRegistradaEn(),
							valor.getRegistradaPorCuentaId());
				})
				.sorted(Comparator.comparingInt(ActividadDeSesionView::orden)
						.thenComparingLong(ActividadDeSesionView::actividadId))
				.toList();
	}

	private Map<Long, ActividadDelCasoSnapshot> delCaso(long organizationId, Sesion sesion) {
		return delCaso(organizationId, sesion.getCasoId());
	}

	private Map<Long, ActividadDelCasoSnapshot> delCaso(long organizationId, Long casoId) {
		if (casoId == null) {
			return Map.of();
		}
		return actividades.delCaso(organizationId, casoId).stream()
				.collect(Collectors.toMap(ActividadDelCasoSnapshot::id, Function.identity(),
						(a, b) -> a));
	}

	private static String nombreDe(Map<Long, ActividadDelCasoSnapshot> porId, Long actividadId) {
		ActividadDelCasoSnapshot actividad = porId.get(actividadId);
		return Objects.requireNonNullElse(actividad == null ? null : actividad.nombre(),
				"Actividad " + actividadId);
	}

	private Sesion sesionLegible(
			OperatingActor actor, long organizationId, long consultorioId, long sesionId) {
		consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
		permissionGuard.requirePermission(new PermissionQuery(
				actor.accountId(),
				PermissionCodes.SESION_REGISTER,
				organizationId,
				consultorioId,
				null,
				Instant.now()));
		return sesiones.findByIdInScope(organizationId, consultorioId, sesionId)
				.filter(Sesion::estaViva)
				.orElseThrow(() -> new SesionNotAccessibleException(sesionId));
	}

	private long membershipDe(OperatingActor actor, long organizationId, long consultorioId) {
		return memberships.findByAccount(organizationId, actor.accountId()).stream()
				.filter(ConsultorioMembershipSnapshot::active)
				.filter(membership -> membership.cubreConsultorio(consultorioId))
				.map(ConsultorioMembershipSnapshot::membershipId)
				.findFirst()
				.orElseThrow(() -> new AccessDeniedException(
						"La cuenta no tiene un vinculo activo con la sede " + consultorioId));
	}

	private static long exigirContexto(OperatingActor actor) {
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La atencion requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}
}
