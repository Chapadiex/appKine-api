package com.akine.portal.application;

import com.akine.person.spi.IdentidadDelPaciente;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.portal.domain.EstadoDeAcceso;
import com.akine.portal.domain.PortalAcceso;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * El documento al aceptar la invitacion, y el paso a ACTIVO cuando se acepta (diseno §5.3).
 *
 * <p>{@link #verificarYContar} devuelve un booleano en vez de lanzar a proposito: asi su
 * transaccion se confirma con el intento contado. Si lanzara, el contador se perderia en el
 * rollback y el tope de cinco intentos no frenaria a nadie.
 */
@Service
public class VerificacionDelPaciente {

	private final PortalRepositoryPorts.AccesoPort accesos;
	private final IdentidadDelPaciente identidad;
	private final AccesoAlPortalService accesoAlPortal;
	private final AuditTrail auditTrail;

	public VerificacionDelPaciente(PortalRepositoryPorts.AccesoPort accesos, IdentidadDelPaciente identidad,
			AccesoAlPortalService accesoAlPortal, AuditTrail auditTrail) {
		this.accesos = accesos;
		this.identidad = identidad;
		this.accesoAlPortal = accesoAlPortal;
		this.auditTrail = auditTrail;
	}

	/** {@code true} si coincide. Si no, cuenta el intento y al quinto revoca el acceso. */
	@Transactional
	public boolean verificarYContar(long organizationId, long invitacionId, String numeroDocumento) {
		Optional<PortalAcceso> pendiente = pendiente(organizationId, invitacionId);
		if (pendiente.isEmpty()) {
			return false;
		}
		PortalAcceso acceso = pendiente.get();
		if (identidad.documentoCoincide(organizationId, acceso.getPersonaId(), numeroDocumento)) {
			return true;
		}
		int intentos = acceso.registrarIntentoFallido();
		auditTrail.record(new AuditEntry(organizationId, null, acceso.getInvitadoPorAccountId(),
				AuditEvents.PORTAL_DOCUMENTO_NO_COINCIDE, AuditEvents.ENTITY_PERSONA, acceso.getPersonaId(),
				null, null, Map.of("intentos", String.valueOf(intentos)), null, AuditEvents.correlationId(),
				Instant.now()));
		if (acceso.agotoLosIntentos()) {
			accesoAlPortal.revocar(acceso, acceso.getInvitadoPorAccountId(),
					"Demasiados intentos con un documento que no coincide");
		} else {
			accesos.saveAndFlush(acceso);
		}
		return false;
	}

	@Transactional(readOnly = true)
	public boolean coincide(long organizationId, long invitacionId, String numeroDocumento) {
		return pendiente(organizationId, invitacionId)
				.map(a -> identidad.documentoCoincide(organizationId, a.getPersonaId(), numeroDocumento))
				.orElse(false);
	}

	/** Dentro de la transaccion de la aceptacion: si falla, la aceptacion entera se revierte. */
	@Transactional
	public void activar(long organizationId, long invitacionId, long accountId, long membershipId) {
		PortalAcceso acceso = pendiente(organizationId, invitacionId).orElseThrow(() ->
				new IllegalStateException("La invitacion " + invitacionId + " no tiene un acceso pendiente"));
		acceso.activar(accountId, membershipId, Instant.now());
		accesos.saveAndFlush(acceso);
		auditTrail.record(new AuditEntry(organizationId, null, accountId, AuditEvents.PORTAL_ACCESO_ACTIVADO,
				AuditEvents.ENTITY_PERSONA, acceso.getPersonaId(), EstadoDeAcceso.INVITADO.name(),
				EstadoDeAcceso.ACTIVO.name(), Map.of("membershipId", String.valueOf(membershipId)), null,
				AuditEvents.correlationId(), Instant.now()));
	}

	private Optional<PortalAcceso> pendiente(long organizationId, long invitacionId) {
		return accesos.porInvitacion(organizationId, invitacionId)
				.filter(a -> a.getEstado() == EstadoDeAcceso.INVITADO);
	}
}
