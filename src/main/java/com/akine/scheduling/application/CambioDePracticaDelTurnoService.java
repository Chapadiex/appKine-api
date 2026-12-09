package com.akine.scheduling.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.scheduling.domain.PermissionCodes;
import com.akine.scheduling.domain.TipoEventoTurno;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.TurnoEvento;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.TurnoConAtencionCerradaException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoEventoRepositoryPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import com.akine.scheduling.spi.AtencionProbe;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Recepcion cambia la practica de un turno: el paciente vino a una evaluacion y se le hace una sesion,
 * o al reves (diseno AKINE-turno-por-practica §5.3).
 *
 * <p>La oferta y la practica cambian <b>juntas</b>: la oferta individual es la practica del centro (V86)
 * y un turno con una y la otra no tendria arreglo. La nueva tiene que ser una practica del centro
 * vigente el dia del turno; si no, 400.
 *
 * <p>Vale hasta el cierre de la atencion. Despues la deuda ya se congelo con la practica del turno y
 * cambiarla dejaria dos versiones de lo que se cobro: 409 {@code turno-con-atencion-cerrada}. Con la
 * atencion abierta el cambio entra, y el cierre cobra la practica nueva.
 *
 * <p>Tampoco vale con el turno ya cobrado (prepago vigente, 08/12/2026): el cobro se calculo con la
 * practica del turno. Mismo 409, con su propio mensaje.
 *
 * <p>El horario no cambia: el paciente ya esta en el centro, y la duracion de la practica nueva no le
 * mueve el turno. <b>Sin lock de sede</b>, igual que las observaciones: no ocupa ni libera lugar.
 */
@Service
public class CambioDePracticaDelTurnoService {

	private static final Logger log = LoggerFactory.getLogger(CambioDePracticaDelTurnoService.class);

	private final TurnoRepositoryPort turnos;
	private final TurnoEventoRepositoryPort eventos;
	private final OfertaDirectory ofertas;
	private final ConsultorioDirectory consultorios;
	private final PermissionGuard permissionGuard;
	private final AtencionProbe atenciones;
	private final PrepagoDeTurnoProbe prepagos;
	private final AgendaDelProfesional agendaDelProfesional;
	private final AuditTrail auditTrail;

	public CambioDePracticaDelTurnoService(
			TurnoRepositoryPort turnos,
			TurnoEventoRepositoryPort eventos,
			OfertaDirectory ofertas,
			ConsultorioDirectory consultorios,
			PermissionGuard permissionGuard,
			AtencionProbe atenciones,
			PrepagoDeTurnoProbe prepagos,
			AgendaDelProfesional agendaDelProfesional,
			AuditTrail auditTrail) {

		this.turnos = turnos;
		this.eventos = eventos;
		this.ofertas = ofertas;
		this.consultorios = consultorios;
		this.permissionGuard = permissionGuard;
		this.atenciones = atenciones;
		this.prepagos = prepagos;
		this.agendaDelProfesional = agendaDelProfesional;
		this.auditTrail = auditTrail;
	}

	/**
	 * @throws TurnoNotAccessibleException       el turno no existe en esa sede (404)
	 * @throws OptimisticLockingFailureException la version quedo vieja (409)
	 * @throws TurnoConAtencionCerradaException  la atencion del turno ya se cerro (409)
	 * @throws IllegalArgumentException          la oferta no es una practica vigente de esta sede (400)
	 */
	@Transactional
	public TurnoView cambiar(
			OperatingActor actor, long consultorioId, long turnoId, long ofertaId, long expectedVersion) {

		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("Cambiar la practica de un turno requiere un contexto de trabajo activo");
		}
		long organizationId = actor.contextOrganizationId();
		ConsultorioSnapshot sede = consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
		PermissionDecision gestion = permissionGuard.requirePermission(new PermissionQuery(
				actor.accountId(), PermissionCodes.TURNO_MANAGE, organizationId, consultorioId, null, Instant.now()));

		Turno turno = turnos.findByIdInScope(organizationId, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
		agendaDelProfesional.exigirPropio(gestion, actor, organizationId, turno.getProfesionalMembershipId());
		if (turno.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException("El turno " + turnoId + " cambio desde que se leyo");
		}
		AtencionProbe.AtencionDeTurno atencion = atenciones.atencionesDe(organizationId, List.of(turnoId)).get(turnoId);
		if (atencion != null && atencion.cerrada()) {
			throw new TurnoConAtencionCerradaException(turnoId);
		}
		if (prepagos.prepagosDe(organizationId, List.of(turnoId)).containsKey(turnoId)) {
			throw TurnoConAtencionCerradaException.cobrado(turnoId);
		}
		if (turno.getOfertaId() == ofertaId) {
			return TurnoView.de(turno);
		}

		LocalDate dia = turno.getInicio().atZone(ZoneId.of(sede.timezone())).toLocalDate();
		OfertaSnapshot nueva = ofertas.find(organizationId, consultorioId, ofertaId)
				.filter(oferta -> !oferta.grupal() && oferta.practicaId() != null)
				.orElseThrow(() -> new IllegalArgumentException(
						"Elegi una practica habilitada en el centro"));
		if (!nueva.vigenteEl(dia)) {
			throw new IllegalArgumentException("La practica «" + nueva.nombreComercial()
					+ "» no esta vigente el " + dia);
		}

		long ofertaAntes = turno.getOfertaId();
		Long practicaAntes = turno.getPracticaId();
		turno.cambiarPractica(nueva.id(), nueva.practicaId());
		Instant ahora = Instant.now();
		Turno guardado = turnos.saveAndFlush(turno);
		eventos.registrar(TurnoEvento.de(
				guardado, TipoEventoTurno.PRACTICA_CAMBIADA, guardado.getEstado(), null, actor.accountId(), ahora));
		Map<String, String> detalles = DetallesDeAuditoriaDeTurno.de(actor, guardado);
		detalles.put("ofertaAntes", String.valueOf(ofertaAntes));
		detalles.put("practicaAntes", String.valueOf(practicaAntes));
		detalles.put("practicaDespues", String.valueOf(guardado.getPracticaId()));
		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(), "TURNO_PRACTICA_CAMBIADA", "Turno", guardado.getId(),
				guardado.getEstado().name(), guardado.getEstado().name(), detalles, null, null, ahora));
		log.info("Practica del turno cambiada: turnoId={} practica {} -> {}", turnoId, practicaAntes,
				guardado.getPracticaId());
		return TurnoView.de(guardado);
	}
}
