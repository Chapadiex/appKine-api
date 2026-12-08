package com.akine.portal.application;

import com.akine.clinical.spi.ContextoClinicoDeAgenda;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.person.spi.CoberturaAplicable;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.application.ReglasDelPortal.CasoParaReservar;
import com.akine.portal.application.TitularDelPortal.Titular;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import com.akine.scheduling.spi.AutogestionDeTurnos;
import com.akine.scheduling.spi.HorarioLibre;
import com.akine.scheduling.spi.ReservaDelPaciente;
import com.akine.scheduling.spi.TurnoDelPaciente;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Los turnos del paciente desde el portal (diseno §5.5 y §5.6). */
@Service
public class TurnosDelPortalService {

	private final TitularDelPortal titular;
	private final AutogestionDeTurnos autogestion;
	private final PortalRepositoryPorts.PoliticaPort politicas;
	private final OfertaDirectory ofertas;
	private final ConsultorioDirectory consultorios;
	private final ContextoClinicoDeAgenda contextoClinico;
	private final CoberturasAplicablesDirectory coberturas;

	public TurnosDelPortalService(TitularDelPortal titular, AutogestionDeTurnos autogestion,
			PortalRepositoryPorts.PoliticaPort politicas, OfertaDirectory ofertas,
			ConsultorioDirectory consultorios, ContextoClinicoDeAgenda contextoClinico,
			CoberturasAplicablesDirectory coberturas) {
		this.titular = titular;
		this.autogestion = autogestion;
		this.politicas = politicas;
		this.ofertas = ofertas;
		this.consultorios = consultorios;
		this.contextoClinico = contextoClinico;
		this.coberturas = coberturas;
	}

	public record TurnoDelPortal(TurnoDelPaciente turno, boolean cancelable, Instant cancelableHasta) {
	}

	/**
	 * Un servicio reservable con los datos de su sede. {@code direccion}, {@code latitud} y
	 * {@code longitud} llegan ya filtrados por la decision de la sede de publicar su ubicacion: si no
	 * la publica son {@code null}, y el portal la muestra solo en la lista, sin mapa ni distancia.
	 */
	public record OfertaDelPortal(long ofertaId, String nombre, long consultorioId, String consultorioNombre,
			String direccion, BigDecimal latitud, BigDecimal longitud, String timezone, int duracionMinutos) {
	}

	public enum Cuando { PROXIMOS, PASADOS }

	// =================================================================================
	// Lecturas
	// =================================================================================

	public List<TurnoDelPortal> listar(OperatingActor actor, Cuando cuando) {
		Titular t = titular.exigir(actor);
		return listar(t, cuando, Instant.now());
	}

	List<TurnoDelPortal> listar(Titular t, Cuando cuando, Instant ahora) {
		if (cuando == Cuando.PROXIMOS) {
			return autogestion.turnosDe(t.organizationId(), t.personaId(), ahora, ahora.plus(Duration.ofDays(365)))
					.stream().filter(TurnoDelPaciente::vivo).map(x -> conPlazo(x, t.politica(), ahora)).toList();
		}
		List<TurnoDelPaciente> pasados = new ArrayList<>(
				autogestion.turnosDe(t.organizationId(), t.personaId(), ahora.minus(Duration.ofDays(180)), ahora));
		pasados.sort(Comparator.comparing(TurnoDelPaciente::inicio).reversed());
		return pasados.stream().limit(50).map(x -> new TurnoDelPortal(x, false, null)).toList();
	}

	public List<OfertaDelPortal> ofertas(OperatingActor actor) {
		Titular t = titular.exigir(actor);
		Set<Long> reservables = politicas.ofertasReservables(t.organizationId());
		List<ContextoClinicoDeAgenda.CasoAgendable> casos =
				contextoClinico.casosActivosDe(t.organizationId(), t.personaId());
		List<ConsultorioSnapshot> activas = consultorios.activas(t.organizationId());
		List<OfertaDelPortal> resultado = new ArrayList<>();
		for (OfertaSnapshot o : ofertas.activasDeLaOrganizacion(t.organizationId())) {
			if (!reservables.contains(o.id()) || o.grupal()) {
				continue;
			}
			if (o.requiereCasoClinico() && ReglasDelPortal.casoCompatible(casos, o.id()).isEmpty()) {
				continue;
			}
			// La práctica del centro (V86) vale en todas las sedes: se ofrece una vez por sede activa,
			// para que el paciente elija dónde atenderse.
			for (ConsultorioSnapshot s : activas) {
				if (o.delCentro() || o.consultorioId() == s.id()) {
					resultado.add(new OfertaDelPortal(o.id(), o.nombreComercial(), s.id(), s.name(),
							s.direccionPublica(), s.latitud(), s.longitud(), s.timezone(), o.duracionMinutos()));
				}
			}
		}
		return resultado;
	}

	public List<HorarioLibre> disponibilidad(OperatingActor actor, long ofertaId, Long consultorioId, LocalDate desde, LocalDate hasta,
			Long profesionalId) {
		Titular t = titular.exigir(actor);
		OfertaSnapshot oferta = reservable(t, ofertaId);
		ConsultorioSnapshot sede = sedeDeLaReserva(t, oferta, consultorioId);
		ZoneId zona = ZoneId.of(sede.timezone());
		Instant ahora = Instant.now();
		Instant primero = ReglasDelPortal.primerInicioReservable(ahora, t.politica());
		Instant ultimo = ReglasDelPortal.ultimoInicioReservable(ahora, t.politica());
		LocalDate min = primero.atZone(zona).toLocalDate();
		LocalDate max = ultimo.atZone(zona).toLocalDate();
		LocalDate d = desde == null || desde.isBefore(min) ? min : desde;
		LocalDate h = hasta == null || hasta.isAfter(max) ? max : hasta;
		if (d.isAfter(h)) {
			return List.of();
		}
		return autogestion.horariosLibres(t.organizationId(), sede.id(), ofertaId, profesionalId,
						d, h.plusDays(1)).stream()
				.filter(x -> !x.desde().isBefore(primero) && !x.desde().isAfter(ultimo))
				.toList();
	}

	// =================================================================================
	// Escrituras
	// =================================================================================

	public TurnoDelPortal reservar(OperatingActor actor, long ofertaId, Long consultorioId, Instant inicio, Long profesionalId,
			String idempotencyKey) {
		Titular t = titular.exigir(actor);
		Instant ahora = Instant.now();
		// Antes que cualquier regla: el reintento de red de una reserva que ya entro devuelve ese turno.
		Optional<TurnoDelPaciente> reintento = autogestion.yaReservado(t.organizationId(), t.personaId(), idempotencyKey);
		if (reintento.isPresent()) {
			return conPlazo(reintento.get(), t.politica(), ahora);
		}
		OfertaSnapshot oferta = reservable(t, ofertaId);
		ConsultorioSnapshot sede = sedeDeLaReserva(t, oferta, consultorioId);
		ReglasDelPortal.exigirVentana(inicio, ahora, t.politica());

		Optional<CasoParaReservar> caso = ReglasDelPortal.casoCompatible(
				contextoClinico.casosActivosDe(t.organizationId(), t.personaId()), ofertaId);
		if (oferta.requiereCasoClinico() && caso.isEmpty()) {
			throw noReservable();
		}
		Long coberturaId = coberturaPorDefecto(t, sede, oferta, inicio);
		if (profesionalId == null && oferta.requiereProfesional()) {
			// El horario elegido ya dice quien atiende: se toma de la misma grilla que se le mostro.
			profesionalId = profesionalDelHorario(t, sede, oferta, inicio);
		}
		try {
			TurnoDelPaciente turno = autogestion.reservar(new ReservaDelPaciente(t.organizationId(),
					sede.id(), ofertaId, t.personaId(), t.accountId(), inicio, profesionalId, coberturaId,
					caso.map(CasoParaReservar::casoId).orElse(null), caso.map(CasoParaReservar::planId).orElse(null),
					t.politica().getMaxTurnosFuturos(), idempotencyKey));
			return conPlazo(turno, t.politica(), ahora);
		} catch (AutogestionDeTurnos.TopeDeTurnosDelPortalException tope) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_TOPE_DE_TURNOS, "Tope de turnos",
					"Ya tenes " + t.politica().getMaxTurnosFuturos()
							+ " turnos reservados desde el portal. Cancela uno o llama al centro.");
		} catch (RuntimeException rechazo) {
			// El modulo scheduling es privado: su excepcion se reconoce por el nombre, como hace identity.
			if ("PlanSinSesionesException".equals(rechazo.getClass().getSimpleName())) {
				throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_PLAN_SIN_SESIONES, "Plan completo",
						"Tu plan de tratamiento no tiene sesiones disponibles para este servicio. Consulta con tu profesional.");
			}
			throw rechazo;
		}
	}

	public TurnoDelPortal cancelar(OperatingActor actor, long turnoId) {
		Titular t = titular.exigir(actor);
		Instant ahora = Instant.now();
		TurnoDelPaciente turno = autogestion.turnosDe(t.organizationId(), t.personaId(),
						ahora.minus(Duration.ofDays(1)), ahora.plus(Duration.ofDays(366))).stream()
				.filter(x -> x.id() == turnoId)
				.findFirst()
				.orElseThrow(() -> new PortalNoEncontradoException("El turno no existe"));
		if (turno.vivo() && !ReglasDelPortal.cancelable(turno.inicio(), ahora, t.politica())) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_CANCELACION_FUERA_DE_PLAZO, "Fuera de plazo",
					"Este turno ya no se puede cancelar desde el portal: llama al centro.");
		}
		return new TurnoDelPortal(autogestion.cancelar(t.organizationId(), t.personaId(), turnoId, t.accountId()),
				false, null);
	}

	// =================================================================================

	private OfertaSnapshot reservable(Titular t, long ofertaId) {
		if (!politicas.ofertasReservables(t.organizationId()).contains(ofertaId)) {
			throw noReservable();
		}
		return ofertas.activasDeLaOrganizacion(t.organizationId()).stream()
				.filter(o -> o.id() == ofertaId && !o.grupal())
				.findFirst()
				.orElseThrow(TurnosDelPortalService::noReservable);
	}

	private Long profesionalDelHorario(Titular t, ConsultorioSnapshot sede, OfertaSnapshot oferta, Instant inicio) {
		LocalDate dia = inicio.atZone(ZoneId.of(sede.timezone())).toLocalDate();
		return autogestion.horariosLibres(t.organizationId(), sede.id(), oferta.id(), null, dia,
						dia.plusDays(1)).stream()
				.filter(h -> h.desde().equals(inicio) && h.profesionalId() != null)
				.map(HorarioLibre::profesionalId)
				.findFirst()
				.orElse(null);
	}

	/** La primera cobertura aplicable para la practica en esa sede; sin practica o sin cobertura, particular. */
	private Long coberturaPorDefecto(Titular t, ConsultorioSnapshot sede, OfertaSnapshot oferta, Instant inicio) {
		LocalDate fecha = inicio.atZone(ZoneId.of(sede.timezone())).toLocalDate();
		return Optional.ofNullable(oferta.practicaId())
				.flatMap(practica -> coberturas.aplicables(t.organizationId(), sede.id(), t.personaId(),
						practica, oferta.id(), fecha).stream().findFirst())
				.map(CoberturaAplicable::coberturaId)
				.orElse(null);
	}

	/**
	 * La sede donde se reserva. Una actividad con sede propia se reserva en la suya; la práctica del
	 * centro (V86), en la que el paciente eligió del listado, que tiene que ser una sede activa del
	 * centro.
	 */
	private ConsultorioSnapshot sedeDeLaReserva(Titular t, OfertaSnapshot oferta, Long consultorioId) {
		if (oferta.delCentro() && consultorioId == null) {
			// Con una sola sede no hay nada que elegir: el cliente viejo (sin consultorioId) sigue andando.
			List<ConsultorioSnapshot> activas = consultorios.activas(t.organizationId());
			if (activas.size() == 1) {
				return activas.get(0);
			}
			throw new IllegalArgumentException("Elegí la sede donde querés atenderte");
		}
		if (!oferta.delCentro() && consultorioId != null && !consultorioId.equals(oferta.consultorioId())) {
			throw new PortalNoEncontradoException("La sede no existe");
		}
		long id = oferta.delCentro() ? consultorioId : oferta.consultorioId();
		return consultorios.find(t.organizationId(), id)
				.filter(ConsultorioSnapshot::active)
				.orElseThrow(() -> new PortalNoEncontradoException("La sede no existe"));
	}

	private static TurnoDelPortal conPlazo(TurnoDelPaciente turno, PortalPolitica p, Instant ahora) {
		boolean cancelable = turno.vivo() && ReglasDelPortal.cancelable(turno.inicio(), ahora, p);
		return new TurnoDelPortal(turno, cancelable, turno.vivo() ? ReglasDelPortal.cancelableHasta(turno.inicio(), p) : null);
	}

	private static ReglaDelPortalException noReservable() {
		return ReglaDelPortalException.conflicto(ProblemType.PORTAL_OFERTA_NO_RESERVABLE, "No reservable",
				"Este servicio no se reserva desde el portal. Consulta con el centro.");
	}
}
