package com.akine.scheduling.application;

import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.PermissionDecision;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.scheduling.domain.PermissionCodes;
import com.akine.scheduling.domain.PoliticaDeAgenda;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.PoliticaDeAgendaRepositoryPort;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * La politica de agenda de la sede (RQ-CAL-04, V56): cuantos sobreturnos admite una misma franja.
 *
 * <p>Leerla es parte de mirar la agenda ({@code turno:read}): la pantalla la necesita para no ofrecer
 * un sobreturno que la sede no admite. Cambiarla es configurar la agenda de la sede
 * ({@code agenda:horario}) y <b>no alcanza el alcance propio</b>: un profesional administra su horario,
 * no una regla que vale para todos los de la sede.
 */
@Service
public class PoliticaDeAgendaService {

	private static final String ENTIDAD = "POLITICA_DE_AGENDA";

	private final PoliticaDeAgendaRepositoryPort politicas;
	private final ConsultorioDirectory consultorios;
	private final SoporteEnAgenda soporte;
	private final AuditTrail auditTrail;

	public PoliticaDeAgendaService(
			PoliticaDeAgendaRepositoryPort politicas, ConsultorioDirectory consultorios, SoporteEnAgenda soporte,
			AuditTrail auditTrail) {
		this.politicas = politicas;
		this.consultorios = consultorios;
		this.soporte = soporte;
		this.auditTrail = auditTrail;
	}

	/**
	 * @param maxSobreturnosPorFranja {@code null} = sin tope; {@code 0} = la sede no admite sobreturnos
	 * @param version                 {@code 0} mientras nadie la guardo
	 */
	public record PoliticaDeAgendaView(long consultorioId, Integer maxSobreturnosPorFranja, long version) {

		static PoliticaDeAgendaView de(PoliticaDeAgenda politica) {
			// +1: la fila nace en version 0 y "0" ya significa "nadie la guardo todavia".
			return new PoliticaDeAgendaView(
					politica.getConsultorioId(), politica.getMaxSobreturnosPorFranja(), politica.getVersion() + 1);
		}
	}

	@Transactional(readOnly = true)
	public PoliticaDeAgendaView ver(OperatingActor actor, long consultorioId) {
		long organizationId = exigirSede(actor, consultorioId);
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);
		return politicas.findDeLaSede(organizationId, consultorioId)
				.map(PoliticaDeAgendaView::de)
				.orElseGet(() -> new PoliticaDeAgendaView(consultorioId, null, 0));
	}

	/**
	 * @throws OptimisticLockingFailureException la version quedo vieja (409)
	 * @throws IllegalArgumentException          tope fuera de rango (400)
	 */
	@Transactional
	public PoliticaDeAgendaView cambiar(
			OperatingActor actor, long consultorioId, Integer maxSobreturnosPorFranja, long expectedVersion) {

		long organizationId = exigirSede(actor, consultorioId);
		PermissionDecision decision =
				soporte.exigir(actor, PermissionCodes.AGENDA_HORARIO, organizationId, consultorioId);
		if (decision.limitadaAActividadPropia()) {
			throw new AccessDeniedException("La politica de agenda vale para toda la sede");
		}

		Instant ahora = Instant.now();
		PoliticaDeAgenda politica = politicas.findDeLaSede(organizationId, consultorioId).orElse(null);
		long versionActual = politica == null ? 0 : politica.getVersion() + 1;
		if (versionActual != expectedVersion) {
			throw new OptimisticLockingFailureException(
					"La politica de agenda cambio desde que se leyo: version " + expectedVersion + " contra "
							+ versionActual);
		}
		Integer anterior = politica == null ? null : politica.getMaxSobreturnosPorFranja();
		if (politica == null) {
			// Dos primeras escrituras simultaneas: la segunda choca contra uk_politica_de_agenda y responde
			// 409, que es lo mismo que habria recibido por version.
			politica = new PoliticaDeAgenda(
					organizationId, consultorioId, maxSobreturnosPorFranja, actor.accountId(), ahora);
		} else {
			politica.cambiar(maxSobreturnosPorFranja, actor.accountId(), ahora);
		}
		PoliticaDeAgenda guardada = politicas.guardar(politica);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("maxSobreturnosPorFranjaAnterior", describir(anterior));
		detalles.put("maxSobreturnosPorFranja", describir(maxSobreturnosPorFranja));
		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(), "POLITICA_DE_AGENDA_CAMBIADA", ENTIDAD,
				guardada.getId(), describir(anterior), describir(maxSobreturnosPorFranja), detalles, null, null,
				ahora));
		return PoliticaDeAgendaView.de(guardada);
	}

	private static String describir(Integer tope) {
		return tope == null ? "SIN_TOPE" : String.valueOf(tope);
	}

	private long exigirSede(OperatingActor actor, long consultorioId) {
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La politica de agenda requiere un contexto de trabajo activo");
		}
		long organizationId = actor.contextOrganizationId();
		consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
		return organizationId;
	}
}
