package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.AccionDelAsistente;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.PedidoDeAccion;
import com.akine.assistant.spi.PedidoDeAccion.TurnoPedido;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.PropuestaDeAccion;
import com.akine.assistant.spi.ResultadoDeAccion;
import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeTurno;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import com.akine.scheduling.application.AgendaDelProfesional;
import com.akine.scheduling.application.AvisoAlPaciente;
import com.akine.scheduling.application.AvisosDeTurno;
import com.akine.scheduling.application.BusquedaDeDisponibilidad;
import com.akine.scheduling.application.DisponibilidadDeTurnosService;
import com.akine.scheduling.application.DisponibilidadView;
import com.akine.scheduling.application.DisponibilidadView.HorarioDisponibleView;
import com.akine.scheduling.application.IdempotencyKeyConflictException;
import com.akine.scheduling.application.OperatingActor;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.application.TurnoView;
import com.akine.scheduling.application.ValidacionDeHorarioView.RecursoLibreView;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.ContextoClinicoInvalidoException;
import com.akine.scheduling.domain.exception.EspacioNoElegibleException;
import com.akine.scheduling.domain.exception.OfertaNoAgendableException;
import com.akine.scheduling.domain.exception.OfertaNotAccessibleException;
import com.akine.scheduling.domain.exception.PersonaNotAccessibleException;
import com.akine.scheduling.domain.exception.PersonaSinPerfilPacienteException;
import com.akine.scheduling.domain.exception.PlanSinSesionesException;
import com.akine.scheduling.domain.exception.ProfesionalNotAccessibleException;
import com.akine.scheduling.domain.exception.RecursoOcupadoException;
import com.akine.scheduling.domain.exception.SedeDadaDeBajaException;
import com.akine.scheduling.domain.exception.SedeSinAgendaException;
import com.akine.scheduling.domain.exception.SlotCompletoException;
import com.akine.scheduling.domain.exception.SlotNoDisponibleException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Optional;

/**
 * Un turno nuevo dicho al asistente ("agendale a Juan kinesiología el martes a las 10 con Laura"):
 * AKINE-asistente-acciones §6.7.
 *
 * <p>{@link #preparar} solo lee: resuelve el servicio y el profesional, interpreta el dia y la hora en
 * la zona de la sede y vuelve a buscar con {@link DisponibilidadDeTurnosService} los horarios libres de
 * ese dia, que es el mismo motor que usa la agenda. <b>Nunca inventa</b>: sin dia o sin hora dichos no
 * hay tarjeta, y si el horario pedido esta ocupado no elige otro, ofrece los libres para elegir.
 *
 * <p>{@link #ejecutar} reserva por {@link TurnoService#reservar}, que revalida todo bajo el lock de la
 * sede, con la clave {@code asistente-accion-<id>}: confirmar dos veces devuelve el mismo turno. El
 * box lo asigna el sistema y el aviso {@code TURNO_RESERVADO} sale como en cualquier reserva. Sin
 * transaccion propia: la reserva abre la suya despues de asegurar las filas-lock.
 *
 * <p>Fuera de alcance: series, sobreturno, cobertura, caso, plan, reprogramar y cancelar.
 */
@Component
class AgendarPorElAsistente implements AccionDelAsistente {

	static final String CLAVE = "asistente-accion-";
	static final int MAX_OBSERVACIONES = Turno.LARGO_DE_OBSERVACIONES;
	static final String SOLO_TU_AGENDA = "Con tu perfil solo podés dar turnos en tu propia agenda.";
	private static final String TURNO_MANAGE = "turno:manage";
	private static final String ROL_PROFESIONAL = "PROFESIONAL";
	private static final int TOPE_DEL_DIA = 200;
	private static final Locale ES_AR = Locale.forLanguageTag("es-AR");
	private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm", ES_AR);

	private final DisponibilidadDeTurnosService disponibilidad;
	private final TurnoService turnos;
	private final OfertaDirectory ofertas;
	private final ConsultorioDirectory consultorios;
	private final ConsultorioMembershipDirectory memberships;
	private final PermissionEvaluator permisos;
	private final AgendaDelProfesional agendaDelProfesional;
	private final AvisosDeTurno avisos;
	private final Clock clock;

	@Autowired
	AgendarPorElAsistente(DisponibilidadDeTurnosService disponibilidad, TurnoService turnos, OfertaDirectory ofertas,
			ConsultorioDirectory consultorios, ConsultorioMembershipDirectory memberships, PermissionEvaluator permisos,
			AgendaDelProfesional agendaDelProfesional, AvisosDeTurno avisos) {
		this(disponibilidad, turnos, ofertas, consultorios, memberships, permisos, agendaDelProfesional, avisos,
				Clock.systemUTC());
	}

	AgendarPorElAsistente(DisponibilidadDeTurnosService disponibilidad, TurnoService turnos, OfertaDirectory ofertas,
			ConsultorioDirectory consultorios, ConsultorioMembershipDirectory memberships, PermissionEvaluator permisos,
			AgendaDelProfesional agendaDelProfesional, AvisosDeTurno avisos, Clock clock) {
		this.disponibilidad = disponibilidad;
		this.turnos = turnos;
		this.ofertas = ofertas;
		this.consultorios = consultorios;
		this.memberships = memberships;
		this.permisos = permisos;
		this.agendaDelProfesional = agendaDelProfesional;
		this.avisos = avisos;
		this.clock = clock;
	}

	@Override
	public TipoDeAccion tipo() {
		return TipoDeAccion.TURNO;
	}

	@Override
	public PropuestaDeAccion preparar(ActorDelAsistente actor, PedidoDeAccion pedido) {
		if (pedido.personaId() == null) {
			return PropuestaDeAccion.sinTarjeta("Decime para quién es el turno.");
		}
		TurnoPedido dicho = pedido.turno();
		boolean sinDia = dicho == null || dicho.fecha() == null;
		boolean sinHora = dicho == null || dicho.hora() == null;
		// Nunca se completa un dia ni una hora que no se dijeron (§6.7): se piden.
		if (sinDia || sinHora) {
			String falta = sinDia && sinHora ? "el día y la hora" : sinDia ? "el día" : "la hora";
			return PropuestaDeAccion.sinTarjeta("¿Para qué día y a qué hora es el turno de " + pedido.personaNombre()
					+ "? Decime " + falta + ".");
		}
		long organizationId = organizacion(actor);
		long sedeId = sede(actor);
		OperatingActor operador = operador(actor);
		ZoneId zona = pedido.zona() == null ? ZonaDeSede.UTC : pedido.zona();
		LocalDate fecha = dicho.fecha();
		Instant pedidoEn = fecha.atTime(dicho.hora()).atZone(zona).toInstant();
		String horaPedida = HORA.format(dicho.hora());

		ConsultorioSnapshot sede = consultorios.find(organizationId, sedeId)
				.orElseThrow(() -> new AccessDeniedException("La sede no esta disponible"));

		// El servicio: por id, por nombre o, si la sede tiene uno solo, ese.
		List<OfertaSnapshot> vigentes = ofertas.activasDeLaSede(organizationId, sedeId).stream()
				.filter(o -> o.vigenteEl(fecha))
				.sorted(Comparator.comparing(OfertaSnapshot::nombreComercial))
				.toList();
		List<OfertaSnapshot> servicios = servicios(vigentes, dicho);
		if (servicios.isEmpty()) {
			return PropuestaDeAccion.sinTarjeta(dicho.oferta() != null || dicho.ofertaId() != null
					? "No encontré ese servicio en esta sede para el " + Periodo.dia(fecha) + "."
					: "Esta sede no tiene servicios para dar turnos el " + Periodo.dia(fecha) + ".");
		}
		OfertaSnapshot oferta = servicios.size() == 1 ? servicios.getFirst() : null;
		List<OpcionDeTarjeta> opcionesDeServicio = servicios.stream()
				.map(o -> new OpcionDeTarjeta(o.id(), o.nombreComercial() + " · " + o.duracionMinutos() + " min"))
				.toList();
		boolean avisoPorMail = AvisoAlPaciente.ENCOLADO.equals(
				avisos.destinoDe(organizationId, pedido.personaId()).estado());
		String observaciones = observaciones(dicho.observaciones());

		List<String> avisosDeTarjeta = new ArrayList<>();
		List<String> bloqueos = new ArrayList<>();
		if (!pedidoEn.isAfter(clock.instant())) {
			bloqueos.add("Ese horario ya pasó: los turnos se dan hacia adelante.");
		}
		if (!sede.agendaHabilitada()) {
			bloqueos.add("La sede todavía no tiene la agenda habilitada: no admite turnos.");
		}
		if (oferta == null || !bloqueos.isEmpty()) {
			// Sin servicio elegido no hay horarios que mirar; con un bloqueo no hay nada que elegir.
			return propuesta(pedido, new TarjetaDeTurno(pedido.personaId(), pedido.personaNombre(),
					oferta == null ? null : oferta.id(), opcionesDeServicio, null, List.of(), fecha,
					bloqueos.isEmpty() ? null : pedidoEn, List.of(), observaciones, horaPedida, avisoPorMail),
					avisosDeTarjeta, bloqueos);
		}

		// Quien atiende. El PROFESIONAL con alcance propio solo en su agenda (TurnoService lo exige igual).
		List<RecursoLibreView> habilitados = oferta.requiereProfesional()
				? disponibilidad.profesionales(operador, sedeId, oferta.id())
				: List.of();
		boolean propio = soloSuAgenda(actor, organizationId, sedeId);
		List<RecursoLibreView> nombrados = nombrados(habilitados, dicho);
		Long profesionalId = null;
		if (propio) {
			List<Long> mios = propios(actor, organizationId, sedeId);
			boolean nombroAOtro = (dicho.profesional() != null || dicho.profesionalId() != null)
					&& nombrados.stream().noneMatch(p -> mios.contains(p.id()));
			if (nombroAOtro) {
				bloqueos.add(SOLO_TU_AGENDA);
				return propuesta(pedido, new TarjetaDeTurno(pedido.personaId(), pedido.personaNombre(), oferta.id(),
						opcionesDeServicio, null, List.of(), fecha, null, List.of(), observaciones, horaPedida,
						avisoPorMail), avisosDeTarjeta, bloqueos);
			}
			profesionalId = habilitados.stream().map(RecursoLibreView::id).filter(mios::contains).findFirst()
					.orElse(null);
			if (oferta.requiereProfesional() && profesionalId == null) {
				return PropuestaDeAccion.sinTarjeta("No estás habilitado para atender " + oferta.nombreComercial()
						+ " en esta sede.");
			}
			habilitados = habilitados.stream().filter(p -> mios.contains(p.id())).toList();
		}
		else if (dicho.profesional() != null || dicho.profesionalId() != null) {
			if (nombrados.isEmpty()) {
				return PropuestaDeAccion.sinTarjeta("No encontré a '" + Objects.requireNonNullElse(dicho.profesional(),
						"ese profesional") + "' entre quienes atienden " + oferta.nombreComercial() + " en esta sede.");
			}
			habilitados = nombrados;
			profesionalId = nombrados.size() == 1 ? nombrados.getFirst().id() : null;
		}
		else if (habilitados.size() == 1) {
			profesionalId = habilitados.getFirst().id();
		}
		if (oferta.requiereProfesional() && habilitados.isEmpty()) {
			return PropuestaDeAccion.sinTarjeta(oferta.nombreComercial() + " no tiene profesionales habilitados en "
					+ "esta sede.");
		}

		// Los libres de ese dia, con el mismo motor que la agenda: solo esos se ofrecen.
		DisponibilidadView vista;
		try {
			vista = disponibilidad.buscar(operador, sedeId, new BusquedaDeDisponibilidad(oferta.id(), profesionalId,
					fecha, fecha.plusDays(1), null, null, null, TOPE_DEL_DIA));
		}
		catch (OfertaNoAgendableException noVigente) {
			bloqueos.add(oferta.nombreComercial() + " no admite turnos ese día.");
			return propuesta(pedido, new TarjetaDeTurno(pedido.personaId(), pedido.personaNombre(), oferta.id(),
					opcionesDeServicio, profesionalId, opciones(habilitados), fecha, null, List.of(), observaciones,
					horaPedida, avisoPorMail), avisosDeTarjeta, bloqueos);
		}
		Set<Long> idsHabilitados = habilitados.stream().map(RecursoLibreView::id).collect(Collectors.toSet());
		List<HorarioDisponibleView> libres = vista.horarios().stream()
				.filter(h -> h.profesionalId() == null || idsHabilitados.isEmpty()
						|| idsHabilitados.contains(h.profesionalId()))
				.toList();
		Set<Long> libresALaHora = libres.stream()
				.filter(h -> h.desde().equals(pedidoEn))
				.map(HorarioDisponibleView::profesionalId)
				.collect(Collectors.toSet());

		Instant inicio = libresALaHora.isEmpty() ? null : pedidoEn;
		List<RecursoLibreView> opcionesDeProfesional = habilitados;
		if (oferta.requiereProfesional() && profesionalId == null && inicio != null) {
			// Sin nombrar a nadie: si a esa hora queda uno solo libre, es ese; si hay varios, se elige entre ellos.
			opcionesDeProfesional = habilitados.stream().filter(p -> libresALaHora.contains(p.id())).toList();
			if (opcionesDeProfesional.size() == 1) {
				profesionalId = opcionesDeProfesional.getFirst().id();
			}
		}
		if (inicio == null) {
			String quien = profesionalId == null ? ""
					: " con " + Objects.requireNonNullElse(etiqueta(opciones(habilitados), profesionalId),
							"el profesional");
			avisosDeTarjeta.add(libres.isEmpty()
					? "No hay horarios libres para " + oferta.nombreComercial() + quien + " el " + Periodo.dia(fecha)
							+ ": elegí otro día."
					: "Las " + horaPedida + " que pediste ya están ocupadas" + quien + ": elegí otro horario.");
		}
		return propuesta(pedido, new TarjetaDeTurno(pedido.personaId(), pedido.personaNombre(), oferta.id(),
				opcionesDeServicio, profesionalId, opciones(opcionesDeProfesional), fecha, inicio,
				horarios(libres, zona), observaciones, horaPedida, avisoPorMail), avisosDeTarjeta, bloqueos);
	}

	@Override
	public ResultadoDeAccion ejecutar(ActorDelAsistente actor, long accionId, Tarjeta confirmada) {
		if (!(confirmada instanceof TarjetaDeTurno tarjeta)) {
			return ResultadoDeAccion.rechazada("Lo confirmado no es un turno.");
		}
		if (tarjeta.ofertaId() == null) {
			return ResultadoDeAccion.rechazada("Falta elegir el servicio.");
		}
		if (tarjeta.inicio() == null) {
			return ResultadoDeAccion.rechazada("Falta elegir el horario.");
		}
		if (tarjeta.profesionalId() == null && !tarjeta.profesionales().isEmpty()) {
			return ResultadoDeAccion.rechazada("Falta elegir el profesional.");
		}
		String observaciones = observaciones(tarjeta.observaciones());
		if (observaciones != null && observaciones.length() > MAX_OBSERVACIONES) {
			return ResultadoDeAccion.rechazada("Las observaciones no pueden pasar de " + MAX_OBSERVACIONES
					+ " caracteres.");
		}
		long organizationId = organizacion(actor);
		long sedeId = sede(actor);
		OperatingActor operador = operador(actor);
		// El recorte de la agenda propia lo exige la reserva con un 403; aca se dice con palabras.
		if (soloSuAgenda(actor, organizationId, sedeId) && !agendaDelProfesional.esDelActor(operador, organizationId, tarjeta.profesionalId())) {
			return ResultadoDeAccion.rechazada(SOLO_TU_AGENDA);
		}

		TurnoView turno;
		try {
			// El box lo asigna el sistema; sin cobertura, caso ni plan (fuera de alcance, §6.7).
			turno = turnos.reservar(operador, sedeId, tarjeta.ofertaId(), new ReservaCommand(tarjeta.personaId(),
					tarjeta.inicio(), tarjeta.profesionalId(), CLAVE + accionId, null, null, null, null, null, null,
					observaciones)).turno();
		}
		catch (RuntimeException rechazo) {
			String motivo = motivoDe(rechazo, tarjeta, clock.instant());
			if (motivo == null) {
				throw rechazo;
			}
			return ResultadoDeAccion.rechazada(motivo);
		}

		ZoneId zona = ZonaDeSede.de(consultorios, organizationId, sedeId);
		LocalDate dia = LocalDate.ofInstant(turno.inicio(), zona);
		String con = turno.profesionalId() == null ? ""
				: Optional.ofNullable(etiqueta(tarjeta.profesionales(), turno.profesionalId()))
						.map(n -> " con " + n).orElse("");
		Map<String, Long> referencias = new LinkedHashMap<>();
		referencias.put("turnoId", turno.id());
		referencias.put("personaId", tarjeta.personaId());
		return ResultadoDeAccion.confirmada(
				"Turno reservado: " + Periodo.dia(dia) + " a las " + HORA.format(turno.inicio().atZone(zona)) + con + ".",
				"/agenda?fecha=" + dia + "&turno=" + turno.id(),
				referencias);
	}

	/**
	 * El motivo legible de un rechazo de la reserva, o {@code null} si no es de negocio (y sigue su
	 * camino). Texto propio y no {@code getMessage()}: los del dominio nombran ids.
	 */
	static String motivoDe(RuntimeException rechazo, TarjetaDeTurno tarjeta, Instant ahora) {
		if (rechazo instanceof SlotNoDisponibleException) {
			return tarjeta.inicio() != null && !tarjeta.inicio().isAfter(ahora)
					? "Ese horario ya pasó: elegí otro."
					: "Ese horario ya no está disponible: elegí otro.";
		}
		if (rechazo instanceof SlotCompletoException) {
			return "Ese horario se completó recién: elegí otro.";
		}
		if (rechazo instanceof RecursoOcupadoException ocupado) {
			return "profesional".equals(ocupado.getRecurso())
					? "El profesional ya tiene otro turno o una clase a esa hora: elegí otro horario."
					: "No queda ningún box libre a esa hora: elegí otro horario.";
		}
		if (rechazo instanceof EspacioNoElegibleException) {
			return "No hay un box que sirva para este servicio a esa hora: elegí otro horario.";
		}
		if (rechazo instanceof PersonaSinPerfilPacienteException) {
			return tarjeta.nombre() + " no tiene el perfil de paciente activo: activalo desde su ficha para darle "
					+ "turnos.";
		}
		if (rechazo instanceof PersonaNotAccessibleException) {
			return "No encuentro a esa persona en el padrón del centro.";
		}
		if (rechazo instanceof IdempotencyKeyConflictException) {
			return "Este turno ya se reservó con otros datos. Volvé a pedirlo.";
		}
		if (rechazo instanceof ContextoClinicoInvalidoException || rechazo instanceof PlanSinSesionesException) {
			return "Este servicio necesita un caso clínico o un plan: reservalo desde la agenda.";
		}
		if (rechazo instanceof OfertaNoAgendableException) {
			return "El servicio no admite turnos ese día.";
		}
		if (rechazo instanceof OfertaNotAccessibleException) {
			return "El servicio ya no existe en esta sede.";
		}
		if (rechazo instanceof ProfesionalNotAccessibleException) {
			return "Ese profesional ya no atiende en esta sede.";
		}
		if (rechazo instanceof SedeSinAgendaException) {
			return "La sede todavía no tiene la agenda habilitada: no admite turnos.";
		}
		if (rechazo instanceof SedeDadaDeBajaException || rechazo instanceof ConsultorioNoAccesibleException) {
			return "La sede no está disponible para dar turnos.";
		}
		if (rechazo instanceof OptimisticLockingFailureException) {
			return "Alguien modificó la agenda recién: volvé a pedirlo.";
		}
		return null;
	}

	/** Por id, por nombre (el igual gana sobre los que lo contienen) o todos si no se dijo. */
	private static List<OfertaSnapshot> servicios(List<OfertaSnapshot> vigentes, TurnoPedido dicho) {
		if (dicho.ofertaId() != null) {
			return vigentes.stream().filter(o -> o.id() == dicho.ofertaId()).toList();
		}
		if (dicho.oferta() == null) {
			return vigentes;
		}
		String buscado = TextoDeBusqueda.plegar(dicho.oferta());
		Map<OfertaSnapshot, String> plegados = new LinkedHashMap<>();
		vigentes.forEach(o -> plegados.put(o, TextoDeBusqueda.plegar(o.nombreComercial())));
		List<OfertaSnapshot> iguales = vigentes.stream().filter(o -> plegados.get(o).equals(buscado)).toList();
		return !iguales.isEmpty() ? iguales
				: vigentes.stream().filter(o -> plegados.get(o).contains(buscado)).toList();
	}

	private static List<RecursoLibreView> nombrados(List<RecursoLibreView> habilitados, TurnoPedido dicho) {
		if (dicho.profesionalId() != null) {
			return habilitados.stream().filter(p -> p.id() == dicho.profesionalId()).toList();
		}
		if (dicho.profesional() == null) {
			return List.of();
		}
		String buscado = TextoDeBusqueda.plegar(dicho.profesional());
		return habilitados.stream().filter(p -> TextoDeBusqueda.plegar(p.nombre()).contains(buscado)).toList();
	}

	/** Las memberships PROFESIONAL vigentes de quien pide en esta sede. */
	private List<Long> propios(ActorDelAsistente actor, long organizationId, long sedeId) {
		Instant ahora = clock.instant();
		return memberships.findByAccount(organizationId, actor.accountId()).stream()
				.filter(m -> m.cubreConsultorio(sedeId) && ROL_PROFESIONAL.equals(m.roleCode()) && m.validAt(ahora))
				.map(m -> m.membershipId())
				.toList();
	}

	/** Si {@code turno:manage} le llega recortado a su propia actividad (el PROFESIONAL). */
	private boolean soloSuAgenda(ActorDelAsistente actor, long organizationId, long sedeId) {
		return permisos.evaluate(new PermissionQuery(actor.accountId(), TURNO_MANAGE, organizationId, sedeId, null,
				clock.instant())).limitadaAActividadPropia();
	}

	private static List<OpcionDeTarjeta> opciones(List<RecursoLibreView> profesionales) {
		return profesionales.stream().map(p -> new OpcionDeTarjeta(p.id(), p.nombre())).toList();
	}

	/** Un horario por hora, aunque lo tengan varios profesionales: el id es el instante en milisegundos. */
	private static List<OpcionDeTarjeta> horarios(List<HorarioDisponibleView> libres, ZoneId zona) {
		return libres.stream()
				.map(HorarioDisponibleView::desde)
				.distinct()
				.sorted()
				.map(desde -> new OpcionDeTarjeta(desde.toEpochMilli(), HORA.format(desde.atZone(zona))))
				.toList();
	}

	private static String etiqueta(List<OpcionDeTarjeta> opciones, long id) {
		return opciones.stream().filter(o -> o.id() == id).map(OpcionDeTarjeta::etiqueta).findFirst().orElse(null);
	}

	private static String observaciones(String texto) {
		return texto == null || texto.isBlank() ? null : texto.strip();
	}

	private static PropuestaDeAccion propuesta(PedidoDeAccion pedido, TarjetaDeTurno tarjeta, List<String> avisos,
			List<String> bloqueos) {
		return new PropuestaDeAccion("Turno para " + pedido.personaNombre(), tarjeta,
				Map.of(PropuestaDeAccion.PERSONA, pedido.personaId()), avisos, bloqueos, null);
	}

	private static OperatingActor operador(ActorDelAsistente actor) {
		return new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(),
				actor.consultorioId(), actor.roleCode());
	}

	/** Sin sede o sin organizacion no hay agenda: 403, como en los servicios. */
	private static long sede(ActorDelAsistente actor) {
		if (actor.consultorioId() == null) {
			throw new AccessDeniedException("El turno requiere un contexto de trabajo activo");
		}
		return actor.consultorioId();
	}

	private static long organizacion(ActorDelAsistente actor) {
		if (actor.organizationId() == null) {
			throw new AccessDeniedException("El turno requiere un contexto de trabajo activo");
		}
		return actor.organizationId();
	}
}
