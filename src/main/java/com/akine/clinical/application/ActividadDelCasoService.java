package com.akine.clinical.application;

import com.akine.clinical.application.AccesoAlCaso.CasoAutorizado;
import com.akine.clinical.domain.ActividadDelCaso;
import com.akine.clinical.domain.PermissionCodes;
import com.akine.clinical.domain.exception.ActividadDelCasoDuplicadaException;
import com.akine.clinical.domain.exception.ActividadDelCasoNotAccessibleException;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.ActividadDelCasoRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Actividades del paciente en el caso (D4, V96): hasta 3 vivas, con nombre unico entre las vivas.
 *
 * <p>Mismas reglas de acceso que las metas: {@code hc:write} mas relacion asistencial o motivo
 * declarado para escribir, con el caso ACTIVO; {@code hc:read} para leer. El alta bloquea el caso:
 * dos altas simultaneas no pueden dejar cuatro actividades. El nombre no va a la auditoria: lo
 * escribe el profesional sobre un paciente.
 */
@Service
public class ActividadDelCasoService {

	private static final Logger log = LoggerFactory.getLogger(ActividadDelCasoService.class);

	private final AccesoAlCaso acceso;
	private final ActividadDelCasoRepositoryPort actividades;

	public ActividadDelCasoService(AccesoAlCaso acceso, ActividadDelCasoRepositoryPort actividades) {
		this.acceso = acceso;
		this.actividades = actividades;
	}

	@Transactional
	public ActividadDelCasoView crear(
			OperatingActor actor, long consultorioId, long casoId, String nombre,
			String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Registrar actividad del caso");
		autorizado.caso().exigirActivo();
		acceso.bloquear(autorizado.caso());

		long organizationId = autorizado.organizationId();
		List<ActividadDelCaso> vivas = actividades.vivasDelCaso(organizationId, casoId);
		exigirNombreLibre(vivas, nombre, null);
		ActividadDelCaso guardada = actividades.saveAndFlush(ActividadDelCaso.nueva(
				organizationId, casoId, nombre, actor.accountId(), vivas));

		acceso.auditar(actor, autorizado, AuditEvents.CASO_ACTIVIDAD_REGISTRADA,
				AuditEvents.ENTITY_CASO_ACTIVIDAD, guardada.getId(),
				Map.of("orden", String.valueOf(guardada.getOrden())),
				"Registrar actividad del caso", Instant.now());
		log.info("Actividad del caso registrada: casoId={} actividadId={}", casoId, guardada.getId());
		return ActividadDelCasoView.de(guardada);
	}

	@Transactional
	@SuppressWarnings("checkstyle:ParameterNumber")
	public ActividadDelCasoView renombrar(
			OperatingActor actor, long consultorioId, long casoId, long actividadId, String nombre,
			long expectedVersion, String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Editar actividad del caso");
		autorizado.caso().exigirActivo();
		acceso.bloquear(autorizado.caso());

		long organizationId = autorizado.organizationId();
		ActividadDelCaso actividad = vivaDelCaso(organizationId, casoId, actividadId);
		if (actividad.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException(
					"La actividad " + actividadId + " cambio desde que se leyo: volve a abrirla");
		}
		exigirNombreLibre(actividades.vivasDelCaso(organizationId, casoId), nombre, actividadId);
		actividad.renombrar(nombre);
		ActividadDelCaso guardada = actividades.saveAndFlush(actividad);

		acceso.auditar(actor, autorizado, AuditEvents.CASO_ACTIVIDAD_EDITADA,
				AuditEvents.ENTITY_CASO_ACTIVIDAD, actividadId, Map.of(),
				"Editar actividad del caso", Instant.now());
		return ActividadDelCasoView.de(guardada);
	}

	@Transactional
	public void sacar(
			OperatingActor actor, long consultorioId, long casoId, long actividadId,
			String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Sacar actividad del caso");
		autorizado.caso().exigirActivo();

		ActividadDelCaso actividad = vivaDelCaso(autorizado.organizationId(), casoId, actividadId);
		Instant ahora = Instant.now();
		actividad.sacar(ahora);
		actividades.save(actividad);

		acceso.auditar(actor, autorizado, AuditEvents.CASO_ACTIVIDAD_SACADA,
				AuditEvents.ENTITY_CASO_ACTIVIDAD, actividadId, Map.of(),
				"Sacar actividad del caso", ahora);
	}

	@Transactional
	public List<ActividadDelCasoView> listar(
			OperatingActor actor, long consultorioId, long casoId, String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_READ, justificacion, "Ver actividades del caso");
		acceso.auditar(actor, autorizado, AuditEvents.CASO_CLINICO_ACCESSED,
				AuditEvents.ENTITY_CASO_CLINICO, casoId, Map.of("alcance", "ACTIVIDADES"),
				"Ver actividades del caso", Instant.now());
		return actividades.vivasDelCaso(autorizado.organizationId(), casoId).stream()
				.map(ActividadDelCasoView::de)
				.toList();
	}

	private ActividadDelCaso vivaDelCaso(long organizationId, long casoId, long actividadId) {
		return actividades.buscarPorId(organizationId, actividadId)
				.filter(actividad -> actividad.getCasoId() == casoId)
				.filter(ActividadDelCaso::estaViva)
				.orElseThrow(() -> new ActividadDelCasoNotAccessibleException(actividadId));
	}

	private static void exigirNombreLibre(List<ActividadDelCaso> vivas, String nombre, Long salvo) {
		vivas.stream()
				.filter(actividad -> salvo == null || !salvo.equals(actividad.getId()))
				.filter(actividad -> actividad.seLlama(nombre))
				.findFirst()
				.ifPresent(existente -> {
					throw new ActividadDelCasoDuplicadaException(existente.getId());
				});
	}
}
