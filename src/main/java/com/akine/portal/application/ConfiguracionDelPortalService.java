package com.akine.portal.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.PortalDatosInvalidosException;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Las reglas del portal de un centro: Organizacion → Portal del paciente (diseno §5.7). */
@Service
public class ConfiguracionDelPortalService {

	static final String TENANT_UPDATE = "tenant:update";

	private final PortalRepositoryPorts.PoliticaPort politicas;
	private final OfertaDirectory ofertas;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;
	private final com.akine.organization.spi.ConsultorioDirectory consultorios;

	public ConfiguracionDelPortalService(PortalRepositoryPorts.PoliticaPort politicas,
			OfertaDirectory ofertas, PermissionGuard permissionGuard, AuditTrail auditTrail,
			com.akine.organization.spi.ConsultorioDirectory consultorios) {
		this.consultorios = consultorios;
		this.politicas = politicas;
		this.ofertas = ofertas;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
	}

	/** La politica vigente, sin chequeo de permisos: la usan los demas servicios del modulo. */
	@Transactional(readOnly = true)
	public PortalPolitica politicaDe(long organizationId) {
		return politicas.de(organizationId).orElseGet(() -> PortalPolitica.porDefecto(organizationId));
	}

	@Transactional(readOnly = true)
	public ConfiguracionDelPortalView leer(OperatingActor actor, long organizationId) {
		exigirAdministrador(actor, organizationId);
		return vista(politicaDe(organizationId), politicas.ofertasReservables(organizationId))
				.conElegibles(elegibles(organizationId));
	}

	@Transactional
	public ConfiguracionDelPortalView actualizar(OperatingActor actor, long organizationId,
			ActualizacionDePolitica cambio, long versionEsperada) {
		exigirAdministrador(actor, organizationId);
		Set<Long> ofertasDelCentro = ofertas.activasDeLaOrganizacion(organizationId).stream()
				.map(OfertaSnapshot::id)
				.collect(Collectors.toSet());
		for (Long ofertaId : cambio.ofertasReservables()) {
			if (!ofertasDelCentro.contains(ofertaId)) {
				throw new PortalDatosInvalidosException(
						"La oferta " + ofertaId + " no existe o no esta activa en este centro");
			}
		}

		PortalPolitica politica = politicaDe(organizationId);
		if (politica.getVersion() != versionEsperada) {
			throw new OptimisticLockingFailureException(
					"La configuracion del portal fue modificada por otra operacion");
		}
		Map<String, String> antes = resumen(politica, politicas.ofertasReservables(organizationId));
		try {
			politica.cambiar(cambio.habilitado(), cambio.invitarAlActivar(), cambio.anticipacionMinimaHoras(),
					cambio.cancelacionHastaHoras(), cambio.maxTurnosFuturos(), cambio.diasHaciaAdelante());
		} catch (IllegalArgumentException fueraDeRango) {
			throw new PortalDatosInvalidosException(fueraDeRango.getMessage());
		}
		PortalPolitica guardada = politicas.saveAndFlush(politica);
		politicas.reemplazarOfertas(organizationId, cambio.ofertasReservables());

		Map<String, String> detalles = new LinkedHashMap<>();
		antes.forEach((k, v) -> detalles.put(k + "Anterior", v));
		detalles.putAll(resumen(guardada, cambio.ofertasReservables()));
		auditTrail.record(new AuditEntry(organizationId, null, actor.accountId(),
				AuditEvents.PORTAL_CONFIGURACION_ACTUALIZADA, AuditEvents.ENTITY_ORGANIZATION, organizationId,
				null, null, detalles, null, AuditEvents.correlationId(), Instant.now()));
		return vista(guardada, cambio.ofertasReservables()).conElegibles(elegibles(organizationId));
	}

	void exigirAdministrador(OperatingActor actor, long organizationId) {
		if (actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		if (actor.contextOrganizationId() != organizationId) {
			throw new PortalNoEncontradoException("La organizacion no existe");
		}
		permissionGuard.requirePermission(
				PermissionQuery.of(actor.accountId(), TENANT_UPDATE, organizationId, Instant.now()));
	}

	private static Map<String, String> resumen(PortalPolitica p, Set<Long> ofertasReservables) {
		Map<String, String> r = new LinkedHashMap<>();
		r.put("habilitado", String.valueOf(p.isHabilitado()));
		r.put("invitarAlActivar", String.valueOf(p.isInvitarAlActivar()));
		r.put("anticipacionMinimaHoras", String.valueOf(p.getAnticipacionMinimaHoras()));
		r.put("cancelacionHastaHoras", String.valueOf(p.getCancelacionHastaHoras()));
		r.put("maxTurnosFuturos", String.valueOf(p.getMaxTurnosFuturos()));
		r.put("diasHaciaAdelante", String.valueOf(p.getDiasHaciaAdelante()));
		r.put("ofertasReservables", new TreeSet<>(ofertasReservables).toString());
		return r;
	}

	private static ConfiguracionDelPortalView vista(PortalPolitica p, Set<Long> ofertasReservables) {
		return new ConfiguracionDelPortalView(p.getOrganizationId(), p.getVersion(), p.isHabilitado(),
				p.isInvitarAlActivar(), p.getAnticipacionMinimaHoras(), p.getCancelacionHastaHoras(),
				p.getMaxTurnosFuturos(), p.getDiasHaciaAdelante(), Set.copyOf(ofertasReservables));
	}

	/** Las ofertas activas e individuales del centro, con su sede: las que se pueden marcar como reservables. */
	private java.util.List<ConfiguracionDelPortalView.OfertaElegible> elegibles(long organizationId) {
		java.util.Map<Long, String> sedes = new java.util.HashMap<>();
		return ofertas.activasDeLaOrganizacion(organizationId).stream()
				.filter(o -> !o.grupal())
				.map(o -> new ConfiguracionDelPortalView.OfertaElegible(o.id(), o.nombreComercial(),
						o.delCentro() ? "Todas las sedes" : sedes.computeIfAbsent(o.consultorioId(), id -> consultorios.find(organizationId, id)
								.map(com.akine.organization.spi.ConsultorioSnapshot::name).orElse(""))))
				.toList();
	}

	public record ActualizacionDePolitica(boolean habilitado, boolean invitarAlActivar,
			int anticipacionMinimaHoras, int cancelacionHastaHoras, int maxTurnosFuturos,
			int diasHaciaAdelante, Set<Long> ofertasReservables) {
	}
}
