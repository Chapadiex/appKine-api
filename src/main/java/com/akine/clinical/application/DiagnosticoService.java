package com.akine.clinical.application;

import com.akine.clinical.domain.Diagnostico;
import com.akine.clinical.domain.PermissionCodes;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.DiagnosticoRepositoryPort;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Catalogo de diagnosticos para abrir casos clinicos: los globales del producto mas los que agrega
 * cada centro. Es una lista de nombres, no datos de un paciente: leer alcanza con pertenecer al
 * tenant; agregar exige {@code hc:write}, el permiso con el que se abre un caso.
 */
@Service
public class DiagnosticoService {

	/** Un diagnostico tal como sale del servicio: la entidad no cruza a la capa api. */
	public record DiagnosticoView(long id, String nombre, boolean propia) {

		static DiagnosticoView de(Diagnostico diagnostico) {
			return new DiagnosticoView(diagnostico.getId(), diagnostico.getNombre(), diagnostico.isPropia());
		}
	}

	/** Un diagnostico y si se creo en este pedido (201) o ya existia (200). */
	public record Alta(DiagnosticoView diagnostico, boolean creada) {
	}

	private final DiagnosticoRepositoryPort diagnosticos;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;

	public DiagnosticoService(DiagnosticoRepositoryPort diagnosticos, PermissionGuard permissionGuard, AuditTrail auditTrail) {
		this.diagnosticos = diagnosticos;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
	}

	@Transactional(readOnly = true)
	public List<DiagnosticoView> visibles(OperatingActor actor) {
		return diagnosticos.visibles(exigirContexto(actor)).stream().map(DiagnosticoView::de).toList();
	}

	/**
	 * Agrega un diagnostico del centro. Si el nombre normalizado ya existe (global o del centro) se
	 * devuelve esa: "Lumbalgia" y " lumbálgia " son el mismo.
	 */
	@Transactional
	public Alta agregar(OperatingActor actor, String nombre) {
		long organizationId = exigirContexto(actor);
		permissionGuard.requirePermission(new PermissionQuery(
				actor.accountId(), PermissionCodes.HC_WRITE, organizationId, actor.consultorioId(), null,
				Instant.now()));

		Diagnostico nueva = new Diagnostico(organizationId, nombre);
		String normalizado = Diagnostico.normalizar(nueva.getNombre());
		var existente = diagnosticos.buscarVisiblePorNormalizado(organizationId, normalizado);
		if (existente.isPresent()) {
			return new Alta(DiagnosticoView.de(existente.get()), false);
		}
		Diagnostico guardada;
		try {
			guardada = diagnosticos.saveAndFlush(nueva);
		} catch (DataIntegrityViolationException choque) {
			// Dos altas iguales a la vez: la otra gano. No hay nada que reintentar.
			throw new org.springframework.dao.OptimisticLockingFailureException(
					"Otra persona agrego ese diagnostico al mismo tiempo: volve a buscarla", choque);
		}
		auditTrail.record(new AuditEntry(organizationId, actor.consultorioId(), actor.accountId(),
				AuditEvents.DIAGNOSTICO_AGREGADO, AuditEvents.ENTITY_DIAGNOSTICO, guardada.getId(), null, null,
				Map.of("nombre", guardada.getNombre()), null, AuditEvents.correlationId(), Instant.now()));
		return new Alta(DiagnosticoView.de(guardada), true);
	}

	private static long exigirContexto(OperatingActor actor) {
		if (actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}
}
