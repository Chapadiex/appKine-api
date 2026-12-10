package com.akine.clinical.application;

import com.akine.clinical.domain.CasoClinico;
import com.akine.clinical.domain.HistoriaClinica;
import com.akine.clinical.domain.exception.CasoClinicoNotAccessibleException;
import com.akine.clinical.domain.port.CasoRepositoryPorts.CasoClinicoRepositoryPort;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.HistoriaClinicaRepositoryPort;
import com.akine.clinical.spi.RelacionAsistencialProbe;
import com.akine.organization.spi.PermissionGuard;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * El camino comun de las operaciones colgadas de un caso por sede
 * ({@code /consultorios/{c}/casos/{casoId}/...}): metas y actividades (V95, V96).
 *
 * <p>Orden: contexto, sede de la ruta igual a la del contexto, caso de la organizacion, historia
 * vigente, y recien entonces el permiso y la relacion asistencial (DP-03). Un caso de otra
 * organizacion o de una historia dada de baja es 404 antes que 403: distinguirlos permitiria
 * censar casos ajenos.
 */
@Component
class AccesoAlCaso {

	private final CasoClinicoRepositoryPort casos;
	private final HistoriaClinicaRepositoryPort historias;
	private final PermissionGuard permissionGuard;
	private final RelacionAsistencialProbe relaciones;
	private final ClinicalSupportAccessAuditor soporte;
	private final AuditTrail auditTrail;

	AccesoAlCaso(
			CasoClinicoRepositoryPort casos,
			HistoriaClinicaRepositoryPort historias,
			PermissionGuard permissionGuard,
			RelacionAsistencialProbe relaciones,
			ClinicalSupportAccessAuditor soporte,
			AuditTrail auditTrail) {
		this.casos = casos;
		this.historias = historias;
		this.permissionGuard = permissionGuard;
		this.relaciones = relaciones;
		this.soporte = soporte;
		this.auditTrail = auditTrail;
	}

	/** El caso autorizado, con la via por la que se concedio el acceso. */
	record CasoAutorizado(CasoClinico caso, AccesoClinico acceso) {

		long organizationId() {
			return caso.getOrganizationId();
		}
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	CasoAutorizado exigir(
			OperatingActor actor,
			long consultorioId,
			long casoId,
			String permiso,
			String justificacion,
			String operacion) {

		if (actor == null || actor.contextOrganizationId() == null || actor.consultorioId() == null) {
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		if (actor.consultorioId() != consultorioId) {
			throw new CasoClinicoNotAccessibleException(casoId);
		}
		long organizationId = actor.contextOrganizationId();
		CasoClinico caso = casos.findByIdAndOrganizationId(casoId, organizationId)
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(casoId));
		HistoriaClinica historia = historias
				.findByIdAndOrganizationId(caso.getHistoriaClinicaId(), organizationId)
				.filter(HistoriaClinica::isVigente)
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(casoId));

		AccesoClinico acceso = AutorizacionClinica.exigir(permissionGuard, relaciones, soporte,
				actor, permiso, historia.getPersonaId(), justificacion, operacion);
		return new CasoAutorizado(caso, acceso);
	}

	/** Bloquea el caso hasta el fin de la transaccion: serializa las altas del mismo caso. */
	void bloquear(CasoClinico caso) {
		casos.bloquear(caso.getOrganizationId(), caso.getId())
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(caso.getId()));
	}

	/** Asienta la operacion en la auditoria, y el uso de acceso de soporte si lo hubo. */
	@SuppressWarnings("checkstyle:ParameterNumber")
	void auditar(
			OperatingActor actor,
			CasoAutorizado autorizado,
			String eventType,
			String entityType,
			Long entityId,
			Map<String, String> detalles,
			String operacion,
			Instant ahora) {

		Map<String, String> conVia = new LinkedHashMap<>(detalles);
		conVia.put("casoId", String.valueOf(autorizado.caso().getId()));
		conVia.put("historiaClinicaId", String.valueOf(autorizado.caso().getHistoriaClinicaId()));
		conVia.put("viaDeAcceso", autorizado.acceso().via());
		auditTrail.record(new AuditEntry(
				autorizado.organizationId(),
				actor.consultorioId(),
				actor.accountId(),
				eventType,
				entityType,
				entityId,
				null,
				null,
				conVia,
				autorizado.acceso().justificacion(),
				AuditEvents.correlationId(),
				ahora));

		if (autorizado.acceso().viaSupportAccess()) {
			soporte.record(new AuditEntry(
					autorizado.organizationId(),
					actor.consultorioId(),
					actor.accountId(),
					"SUPPORT_ACCESS_USED",
					AuditEvents.ENTITY_CASO_CLINICO,
					autorizado.caso().getId(),
					null,
					null,
					Map.of("operacion", operacion),
					autorizado.acceso().justificacion(),
					AuditEvents.correlationId(),
					ahora));
		}
	}
}
