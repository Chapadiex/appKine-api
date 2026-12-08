package com.akine.scheduling.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.scheduling.domain.OrigenDeTurno;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.OfertaNotAccessibleException;
import com.akine.scheduling.domain.exception.TurnoConAtencionException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import com.akine.scheduling.spi.AtencionProbe;
import com.akine.scheduling.spi.AutogestionDeTurnos;
import com.akine.scheduling.spi.HorarioLibre;
import com.akine.scheduling.spi.ReservaDelPaciente;
import com.akine.scheduling.spi.TurnoDelPaciente;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Implementacion de {@link AutogestionDeTurnos}: el mismo motor y la misma escritura que recepcion,
 * con el paciente como actor y sin {@code turno:manage}.
 */
@Service
public class AutogestionDeTurnosService implements AutogestionDeTurnos {

	static final String ROL_PACIENTE = "PACIENTE";
	private static final int MAXIMO_DE_HORARIOS = 60;

	private final TurnoRepositoryPort turnos;
	private final TurnoService turnoService;
	private final CicloDeTurnoService ciclo;
	private final AgendaService agenda;
	private final DisponibilidadDeTurnosService disponibilidad;
	private final ConsultorioDirectory consultorios;
	private final OfertaDirectory ofertas;
	private final NombresDeAgenda nombres;
	private final AtencionProbe atenciones;

	public AutogestionDeTurnosService(TurnoRepositoryPort turnos, TurnoService turnoService,
			CicloDeTurnoService ciclo, AgendaService agenda, DisponibilidadDeTurnosService disponibilidad,
			ConsultorioDirectory consultorios, OfertaDirectory ofertas, NombresDeAgenda nombres,
			AtencionProbe atenciones) {
		this.turnos = turnos;
		this.turnoService = turnoService;
		this.ciclo = ciclo;
		this.agenda = agenda;
		this.disponibilidad = disponibilidad;
		this.consultorios = consultorios;
		this.ofertas = ofertas;
		this.nombres = nombres;
		this.atenciones = atenciones;
	}

	@Override
	@Transactional(readOnly = true)
	public List<TurnoDelPaciente> turnosDe(long organizationId, long personaId, Instant desde, Instant hasta) {
		return proyectar(organizationId, turnos.findDeLaPersonaEnOrganizacion(organizationId, personaId, desde, hasta));
	}

	@Override
	@Transactional(readOnly = true)
	public List<HorarioLibre> horariosLibres(long organizationId, long consultorioId, long ofertaId,
			Long profesionalId, LocalDate desde, LocalDate hasta) {
		ConsultorioSnapshot sede = consultorios.find(organizationId, consultorioId)
				.filter(ConsultorioSnapshot::active)
				.orElseThrow(() -> new OfertaNotAccessibleException(ofertaId));
		AgendaView vista = agenda.calcular(organizationId, sede, consultorioId, ofertaId, desde, hasta, profesionalId);
		List<AgendaView.SlotDisponible> libres = new ArrayList<>();
		for (AgendaView.DiaDeAgenda dia : vista.dias()) {
			for (AgendaView.SlotDisponible slot : dia.slots()) {
				if (slot.cupoLibre() > 0 && libres.size() < MAXIMO_DE_HORARIOS) {
					libres.add(slot);
				}
			}
		}
		return disponibilidad.conNombres(organizationId, libres).stream()
				.map(h -> new HorarioLibre(h.desde(), h.hasta(), h.profesionalId(), h.profesionalNombre()))
				.toList();
	}

	@Override
	public TurnoDelPaciente reservar(ReservaDelPaciente r) {
		Objects.requireNonNull(r.idempotencyKey(), "La reserva del portal exige una clave de idempotencia");
		long org = r.organizationId();
		ConsultorioSnapshot sede = consultorios.find(org, r.consultorioId())
				.orElseThrow(() -> new OfertaNotAccessibleException(r.ofertaId()));
		OperatingActor actor = actorDelPaciente(r.accountId(), org, r.consultorioId());
		ReservaCommand command = new ReservaCommand(r.personaId(), r.inicio(), r.profesionalId(), r.idempotencyKey(),
				r.coberturaId(), null, r.casoId(), r.planId(), OrigenDeTurno.PORTAL, null, null);

		// Bajo el lock de la sede: dos reservas simultaneas del mismo paciente en la misma sede no
		// pasan el tope. En dos sedes distintas si pueden pasarlo por uno (diseno §5.6): es un limite
		// de cortesia, no un invariante.
		Runnable tope = () -> {
			if (turnos.contarFuturosDeLaPersonaPorOrigen(org, r.personaId(), OrigenDeTurno.PORTAL, Instant.now())
					>= r.maxTurnosFuturos()) {
				throw new TopeDeTurnosDelPortalException(r.maxTurnosFuturos());
			}
		};
		ResultadoDeReserva resultado = turnoService.reservarAutorizado(
				actor, org, sede, r.consultorioId(), r.ofertaId(), command, tope);
		return releer(org, r.consultorioId(), resultado.turno().id());
	}

	@Override
	@Transactional(readOnly = true)
	public java.util.Optional<TurnoDelPaciente> yaReservado(long organizationId, long personaId, String idempotencyKey) {
		return turnos.findByIdempotencyKey(organizationId, idempotencyKey)
				.filter(t -> Objects.equals(t.getPersonaId(), personaId))
				.map(t -> proyectar(organizationId, List.of(t)).getFirst());
	}

	@Override
	@Transactional
	public TurnoDelPaciente cancelar(long organizationId, long personaId, long turnoId, long accountId) {
		Turno turno = turnos.findByIdEnOrganizacion(organizationId, turnoId)
				.filter(t -> Objects.equals(t.getPersonaId(), personaId))
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
		if (atenciones.tieneAtencion(organizationId, turno.getConsultorioId(), turno.getId())) {
			throw new TurnoConAtencionException(turno.getId());
		}
		ConsultorioSnapshot sede = consultorios.find(organizationId, turno.getConsultorioId())
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
		Turno cancelado = ciclo.aplicarCancelacion(actorDelPaciente(accountId, organizationId, turno.getConsultorioId()),
				sede, turno, "Cancelado por el paciente desde el portal",
				com.akine.scheduling.domain.OrigenDeCancelacion.PACIENTE, Instant.now());
		return proyectar(organizationId, List.of(cancelado)).getFirst();
	}

	// =================================================================================

	private TurnoDelPaciente releer(long org, long consultorioId, long turnoId) {
		Turno turno = turnos.findByIdInScope(org, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
		return proyectar(org, List.of(turno)).getFirst();
	}

	private static OperatingActor actorDelPaciente(long accountId, long org, long consultorioId) {
		return new OperatingActor(accountId, false, org, consultorioId, ROL_PACIENTE);
	}

	private List<TurnoDelPaciente> proyectar(long org, List<Turno> lista) {
		if (lista.isEmpty()) {
			return List.of();
		}
		Set<Long> profesionales = new HashSet<>();
		Map<Long, ConsultorioSnapshot> sedes = new HashMap<>();
		Map<Long, OfertaSnapshot> ofertasPorId = new HashMap<>();
		for (Turno t : lista) {
			if (t.getProfesionalMembershipId() != null) {
				profesionales.add(t.getProfesionalMembershipId());
			}
			sedes.computeIfAbsent(t.getConsultorioId(), id -> consultorios.find(org, id).orElse(null));
			ofertasPorId.computeIfAbsent(t.getOfertaId(),
					id -> ofertas.find(org, t.getConsultorioId(), id).orElse(null));
		}
		Map<Long, String> nombresDeProfesionales = nombres.profesionales(org, profesionales);
		return lista.stream().map(t -> {
			ConsultorioSnapshot sede = sedes.get(t.getConsultorioId());
			OfertaSnapshot oferta = ofertasPorId.get(t.getOfertaId());
			return new TurnoDelPaciente(t.getId(), t.getConsultorioId(),
					sede == null ? null : sede.name(), sede == null ? null : sede.direccionPublica(),
					sede == null ? "UTC" : sede.timezone(), t.getOfertaId(),
					oferta == null ? null : oferta.nombreComercial(),
					t.getProfesionalMembershipId() == null ? null : nombresDeProfesionales.get(t.getProfesionalMembershipId()),
					t.getInicio(), t.getFin(), t.getEstado().name(),
					t.getOrigen() == null ? null : t.getOrigen().name(), t.getCasoId(), t.estaVivo(), t.getPracticaId());
		}).toList();
	}
}
