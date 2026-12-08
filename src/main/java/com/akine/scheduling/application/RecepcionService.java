package com.akine.scheduling.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.clinical.spi.ContextoClinicoDeAgenda;
import com.akine.scheduling.application.SesionesDelPlan.ResumenDelPlan;
import com.akine.scheduling.domain.EstadoRecepcion;
import com.akine.scheduling.domain.EstadoTurno;
import com.akine.scheduling.spi.AtencionProbe;
import com.akine.scheduling.spi.AtencionProbe.AtencionDeTurno;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.scheduling.domain.PermissionCodes;
import com.akine.scheduling.domain.Recepcion;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.RecepcionRepositoryPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * La agenda del dia de una sede (M13, AKINE-05.04 reducida).
 *
 * <h2>La pregunta que contesta, y que hasta ahora no se podia hacer</h2>
 *
 * <p>Un centro abre el dia preguntando <b>quien viene hoy</b>. Antes de esta etapa no habia forma
 * de contestarlo: la unica lectura de agenda era {@code AgendaService}, que devuelve <b>slots
 * libres de UNA oferta</b> —lo que necesita quien va a reservar, no quien va a recibir—. Tampoco
 * existia la lectura de un turno solo, y por eso la pantalla del ciclo de vida tuvo que
 * reconstruir el estado desde el historial.
 *
 * <h2>Por que es una clase aparte de CicloDeTurnoService</h2>
 *
 * <p>Esto es <b>solo lectura</b> y aquello es la maquina de estados. Mezclarlas haria que la clase
 * que decide si un turno se puede cancelar cargue tambien con resolver nombres de pacientes y
 * nombres comerciales de ofertas, que es trabajo de presentacion. Las transiciones de recepcion
 * viven en {@link CicloDeRecepcionService} desde E-4 (DP-16), con su maquina de estados propia.
 *
 * <h2>El dia se calcula en la zona de la SEDE</h2>
 *
 * <p>Un turno se guarda como instante UTC, pero "el 7 de septiembre" es una fecha local. Convertir
 * con la zona del servidor —o peor, con la del navegador de la recepcionista— haria que la agenda
 * empiece y termine en horas distintas segun quien mire. La zona sale de
 * {@code ConsultorioSnapshot}, que es la misma que usa el motor de slots.
 *
 * <h2>PHI minima</h2>
 *
 * <p>La respuesta lleva nombre, documento y el nombre comercial de la oferta. <b>Nada clinico.</b>
 * Quien atiende el mostrador no necesita saber por que viene el paciente para decirle que pase, y
 * el plan lo pide explicito.
 */
@Service
public class RecepcionService {

	private final TurnoRepositoryPort turnos;
	private final RecepcionRepositoryPort recepciones;
	private final ConsultorioDirectory consultorios;
	private final PacienteDirectory pacientes;
	private final OfertaDirectory ofertas;
	private final SoporteEnAgenda soporte;
	private final PrepagoDeRecepcion prepago;
	private final NombresDeAgenda nombres;
	private final AtencionProbe atenciones;
	private final ContextoClinicoDeAgenda contextoClinico;
	private final SesionesDelPlan sesionesDelPlan;
	private final ReprogramacionesDeTurnos reprogramaciones;

	public RecepcionService(
			TurnoRepositoryPort turnos,
			RecepcionRepositoryPort recepciones,
			ConsultorioDirectory consultorios,
			PacienteDirectory pacientes,
			OfertaDirectory ofertas,
			SoporteEnAgenda soporte,
			PrepagoDeRecepcion prepago,
			NombresDeAgenda nombres,
			AtencionProbe atenciones,
			ContextoClinicoDeAgenda contextoClinico,
			SesionesDelPlan sesionesDelPlan,
			ReprogramacionesDeTurnos reprogramaciones) {

		this.turnos = turnos;
		this.recepciones = recepciones;
		this.consultorios = consultorios;
		this.pacientes = pacientes;
		this.ofertas = ofertas;
		this.soporte = soporte;
		this.prepago = prepago;
		this.nombres = nombres;
		this.atenciones = atenciones;
		this.contextoClinico = contextoClinico;
		this.sesionesDelPlan = sesionesDelPlan;
		this.reprogramaciones = reprogramaciones;
	}

	/**
	 * Los turnos de una sede en un dia, del mas temprano al mas tarde.
	 *
	 * <p><b>Incluye los cancelados.</b> No es un descuido: alguien puede presentarse en el mostrador
	 * a un turno que se cancelo, y una lista que los esconda deja a la recepcionista sin nada que
	 * decirle. Vienen con su motivo, que es lo que hace util verlos.
	 *
	 * <p>Exige {@code turno:read} y no {@code turno:manage}: mirar quien viene hoy es leer la
	 * agenda, no operarla.
	 *
	 * @throws ConsultorioNoAccesibleException la sede no existe o es de otro tenant (404)
	 */
	@Transactional(readOnly = true)
	public AgendaDelDiaView delDia(OperatingActor actor, long consultorioId, LocalDate fecha) {
		long organizationId = exigirContexto(actor);
		ConsultorioSnapshot sede = exigirSede(organizationId, consultorioId);
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);

		ZoneId zona = ZoneId.of(sede.timezone());
		Instant desde = fecha.atStartOfDay(zona).toInstant();
		Instant hasta = fecha.plusDays(1).atStartOfDay(zona).toInstant();

		List<Turno> delDia = turnos.findDeLaSedeEnVentana(
				organizationId, consultorioId, desde, hasta);

		// La zona viaja SIEMPRE, tambien en un dia vacio. Es un dato de la sede y no de los
		// turnos: si solo se enviara cuando hay alguno, la pantalla tendria que deducirla de
		// otro lado justo el dia en que no hay nada de donde deducirla.
		return new AgendaDelDiaView(
				fecha,
				sede.timezone(),
				delDia.isEmpty() ? List.of() : componer(organizationId, consultorioId, delDia));
	}

	/**
	 * Los turnos de una sede que empiezan en {@code [desde, hasta)}, para el calendario (DP-45).
	 *
	 * <p>Las fechas son dias locales de la sede, igual que {@link #delDia}; {@code hasta} es
	 * exclusivo y el rango tiene tope ({@link VentanaDeAgenda#VENTANA_MAXIMA_TURNOS_DIAS}), asi que
	 * la respuesta va sin paginar. Los cancelados quedan afuera salvo {@code incluirCancelados}:
	 * el calendario muestra lo reservado, a diferencia de la recepcion del dia.
	 *
	 * <p>Mismo permiso que la agenda del dia: {@code turno:read}. Reusa {@link #componer}, asi que
	 * pacientes, ofertas, recepciones y prepago se piden en lote; los nombres de profesional, en dos
	 * consultas mas para todo el rango.
	 *
	 * @param profesionalId membership del profesional para acotar, o {@code null}
	 * @param ofertaId      oferta para acotar, o {@code null}
	 */
	@Transactional(readOnly = true)
	public TurnosDeSedeView delRango(
			OperatingActor actor, long consultorioId, LocalDate desde, LocalDate hasta,
			Long profesionalId, Long ofertaId, boolean incluirCancelados) {
		return delRango(actor, consultorioId, desde, hasta, profesionalId, ofertaId, incluirCancelados,
				FiltroDeTurnos.NINGUNO);
	}

	/**
	 * {@link #delRango(OperatingActor, long, LocalDate, LocalDate, Long, Long, boolean)} acotado ademas
	 * por estado y por persona (agenda operativa). Un {@code CANCELADO} pedido en el filtro trae los
	 * cancelados aunque {@code incluirCancelados} sea {@code false}.
	 */
	@Transactional(readOnly = true)
	public TurnosDeSedeView delRango(
			OperatingActor actor, long consultorioId, LocalDate desde, LocalDate hasta,
			Long profesionalId, Long ofertaId, boolean incluirCancelados, FiltroDeTurnos filtro) {

		long organizationId = exigirContexto(actor);
		ConsultorioSnapshot sede = exigirSede(organizationId, consultorioId);
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);
		VentanaDeAgenda.exigirValida(desde, hasta, VentanaDeAgenda.VENTANA_MAXIMA_TURNOS_DIAS);

		ZoneId zona = ZoneId.of(sede.timezone());
		List<Turno> lote = turnos.findDeLaSedeEnVentana(
						organizationId, consultorioId,
						desde.atStartOfDay(zona).toInstant(), hasta.atStartOfDay(zona).toInstant())
				.stream()
				.filter(t -> filtro.incluyeCancelados(incluirCancelados) || t.getEstado() != EstadoTurno.CANCELADO)
				.filter(t -> profesionalId == null || profesionalId.equals(t.getProfesionalMembershipId()))
				.filter(t -> ofertaId == null || ofertaId.equals(t.getOfertaId()))
				.filter(t -> filtro.admitePersona(t.getPersonaId()))
				.toList();

		if (lote.isEmpty()) {
			return new TurnosDeSedeView(desde, hasta, sede.timezone(), List.of());
		}
		return new TurnosDeSedeView(desde, hasta, sede.timezone(),
				componer(organizationId, consultorioId, lote).stream()
						.filter(filtro::admite)
						.map(t -> new TurnoDeCalendarioView(t, t.operativo().profesionalNombre()))
						.toList());
	}

	/**
	 * Los turnos de una persona en una sede (TURNO.md §2, Paciente 360): el historial, los mas nuevos
	 * primero; con {@code soloFuturos}, el mas cercano primero.
	 *
	 * @param soloFuturos {@code true} deja afuera lo que ya paso y lo cancelado
	 */
	@Transactional(readOnly = true)
	public TurnosDePersonaView deLaPersona(
			OperatingActor actor, long consultorioId, long personaId, boolean soloFuturos, int pagina, int tamano) {

		long organizationId = exigirContexto(actor);
		ConsultorioSnapshot sede = exigirSede(organizationId, consultorioId);
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);

		Instant ahora = Instant.now();
		long total = turnos.contarDeLaPersonaEnSede(organizationId, consultorioId, personaId, soloFuturos, ahora);
		List<Turno> lote = total == 0
				? List.of()
				: turnos.findDeLaPersonaEnSede(organizationId, consultorioId, personaId, soloFuturos, ahora, pagina, tamano);
		return new TurnosDePersonaView(sede.timezone(), total,
				lote.isEmpty() ? List.of() : componer(organizationId, consultorioId, lote).stream()
						.map(t -> new TurnoDeCalendarioView(t, t.operativo().profesionalNombre()))
						.toList());
	}

	/** Lo operativo de cada turno, en una consulta por fuente y nunca una por turno. */
	private Map<Long, OperativoDeTurnoView> operativoDe(
			long organizationId, List<Turno> lote, Map<Long, Recepcion> recepcionDe) {

		Map<Long, AtencionDeTurno> atencionDe = atenciones.atencionesDe(
				organizationId, lote.stream().map(Turno::getId).toList());
		Map<Long, String> profesionales = nombres.profesionales(organizationId,
				lote.stream().map(Turno::getProfesionalMembershipId).filter(Objects::nonNull)
						.collect(Collectors.toSet()));
		Map<Long, String> espacios = nombres.espacios(organizationId,
				lote.stream().map(Turno::getEspacioId).filter(Objects::nonNull).collect(Collectors.toSet()),
				Instant.now());
		Map<Long, Integer> numerosDeCaso = contextoClinico.numerosDeCaso(organizationId,
				lote.stream().map(Turno::getCasoId).filter(Objects::nonNull).collect(Collectors.toSet()));

		Map<Long, ResumenDelPlan> resumenes = new HashMap<>();
		for (Long planId : lote.stream().map(Turno::getPlanId).filter(Objects::nonNull).collect(Collectors.toSet())) {
			contextoClinico.plan(organizationId, planId).ifPresent(
					plan -> resumenes.put(planId, sesionesDelPlan.resumir(organizationId, plan)));
		}

		Map<Long, ReprogramacionDeTurnoView> movidos = reprogramaciones.de(organizationId, lote);

		Map<Long, OperativoDeTurnoView> operativos = new HashMap<>();
		for (Turno turno : lote) {
			AtencionDeTurno atencion = atencionDe.get(turno.getId());
			ResumenDelPlan resumen = turno.getPlanId() == null ? null : resumenes.get(turno.getPlanId());
			var item = resumen == null ? null : resumen.item(turno.getOfertaId());
			operativos.put(turno.getId(), new OperativoDeTurnoView(
					estadoOperativo(turno, recepcionDe.get(turno.getId()), atencion),
					turno.getCasoId(),
					turno.getCasoId() == null ? null : numerosDeCaso.get(turno.getCasoId()),
					turno.getPlanId(),
					resumen == null ? null : resumen.numeroDeTurno().get(turno.getId()),
					item == null ? null : item.planificadas(),
					turno.isSobreturno(),
					turno.getSobreturnoMotivo(),
					turno.getProfesionalMembershipId() == null ? null : profesionales.get(turno.getProfesionalMembershipId()),
					turno.getEspacioId() == null ? null : espacios.get(turno.getEspacioId()),
					atencion == null ? null : atencion.sesionId(),
					turno.getOrigenCancelacion() == null ? null : turno.getOrigenCancelacion().name(),
					turno.getAusenciaConsumeSesion(),
					turno.getObservaciones(),
					turno.getTurnoOrigenId(),
					movidos.containsKey(turno.getId()) ? movidos.get(turno.getId()).cantidad() : 0,
					movidos.get(turno.getId())));
		}
		return operativos;
	}

	/** La foto combinada de las tres maquinas. Ver {@link OperativoDeTurnoView}. */
	static String estadoOperativo(Turno turno, Recepcion recepcion, AtencionDeTurno atencion) {
		if (turno.getEstado() == EstadoTurno.CANCELADO) {
			return "CANCELADO";
		}
		if (atencion != null) {
			return atencion.cerrada() ? "ATENDIDO" : "EN_ATENCION";
		}
		if (turno.getEstado() == EstadoTurno.AUSENTE) {
			return "AUSENTE";
		}
		if (recepcion != null && recepcion.getEstado() == EstadoRecepcion.RETIRADO) {
			return "RETIRADO";
		}
		if (recepcion != null && recepcion.estaAbierta()) {
			return "PRESENTE";
		}
		return turno.getEstado().name();
	}

	/**
	 * Un turno solo, con el paciente y la oferta ya resueltos.
	 *
	 * <p>Existe porque <b>no habia ninguna forma de leer un turno</b>: el contrato solo publicaba
	 * la agenda de slots libres y el historial de transiciones, asi que una pantalla que llegara
	 * por un enlace directo tenia que deducir el estado del turno a partir de sus eventos. Eso es
	 * fragil y ademas obliga a leer todo el historial para mostrar una linea.
	 *
	 * @throws TurnoNotAccessibleException el turno no existe en esa sede (404)
	 */
	@Transactional(readOnly = true)
	public TurnoDelDiaView ver(OperatingActor actor, long consultorioId, long turnoId) {
		long organizationId = exigirContexto(actor);
		exigirSede(organizationId, consultorioId);
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);

		Turno turno = turnos.findByIdInScope(organizationId, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));

		return componer(organizationId, consultorioId, List.of(turno)).get(0);
	}

	/**
	 * Resuelve nombres para un lote de turnos.
	 *
	 * <p><b>Una consulta por fuente, no una por turno ni por oferta.</b> Los pacientes se piden
	 * todos juntos —para eso nacio {@code PacienteDirectory.findAll}— y las ofertas del lote
	 * tambien, con {@code OfertaDirectory.findTodas}. Antes se cacheaban por id dentro de la
	 * llamada: no se repetia la misma oferta, pero una sede con una oferta por profesional pagaba
	 * una consulta por cada una, y otra por su precio en el prepago (docs/carga.md §6.4).
	 */
	private List<TurnoDelDiaView> componer(
			long organizationId, long consultorioId, List<Turno> lote) {

		Map<Long, PacienteSnapshot> personas = pacientes.findAll(
				organizationId, lote.stream().map(Turno::getPersonaId).toList());

		// La recepcion vigente de cada turno, en una sola consulta (E-4). Desde DP-16 la llegada no
		// esta en el turno: sin esto la agenda del dia no sabria quien ya llego.
		Map<Long, Recepcion> recepcionDe = recepciones
				.findVigentesDeTurnos(organizationId, lote.stream().map(Turno::getId).toList())
				.stream()
				.collect(Collectors.toMap(Recepcion::getTurnoId, Function.identity()));

		// El prepago de cada turno, con o sin recepcion (E-6, E-8): una consulta a billing para todo
		// el lote y una por oferta distinta.
		Map<Long, PrepagoView> prepagoDe = prepago.de(organizationId, consultorioId, lote, recepcionDe);

		Map<Long, OfertaSnapshot> ofertaDe = ofertas.findTodas(organizationId, consultorioId,
				lote.stream().map(Turno::getOfertaId).distinct().toList());
		Map<Long, OperativoDeTurnoView> operativos = operativoDe(organizationId, lote, recepcionDe);
		Map<Long, String> practicaDe = nombres.practicas(organizationId,
				lote.stream().map(Turno::getPracticaId).toList());
		return lote.stream()
				.map(turno -> new TurnoDelDiaView(
						turno.getId(),
						turno.getInicio(),
						turno.getFin(),
						turno.getEstado().name(),
						turno.getPersonaId(),
						nombreDe(personas.get(turno.getPersonaId())),
						documentoDe(personas.get(turno.getPersonaId())),
						turno.getOfertaId(),
						nombreComercialDe(ofertaDe.get(turno.getOfertaId())),
						turno.getProfesionalMembershipId(),
						turno.getEspacioId(),
						llegadaDe(recepcionDe.get(turno.getId())),
						turno.getMotivoCancelacion(),
						turno.getSerieId(),
						turno.getCoberturaId(),
						turno.getVersion(),
						recepcionDe.containsKey(turno.getId())
								? RecepcionView.de(recepcionDe.get(turno.getId()),
										prepagoDe.get(turno.getId()))
								: null,
						prepagoDe.get(turno.getId()),
						operativos.get(turno.getId()),
						turno.getPracticaId(),
						turno.getPracticaId() == null ? null : practicaDe.get(turno.getPracticaId())))
				.toList();
	}

	private static Instant llegadaDe(Recepcion recepcion) {
		return recepcion == null ? null : recepcion.getLlegadaEn();
	}

	/**
	 * El nombre del paciente, o un marcador si la ficha ya no esta.
	 *
	 * <p>Una persona dada de baja despues de reservar deja su turno en pie —el turno es un hecho de
	 * la agenda— y la lista tiene que poder mostrarlo igual. Devolver {@code null} obligaria a
	 * cada consumidor a decidir que poner; devolver la lista sin ese turno escondería una fila que
	 * ocupa un lugar real en la agenda del profesional.
	 */
	static String nombreDe(PacienteSnapshot paciente) {
		return paciente == null ? "(ficha no disponible)" : paciente.nombreCompleto();
	}

	static String documentoDe(PacienteSnapshot paciente) {
		if (paciente == null || paciente.numeroDocumento() == null) {
			return null;
		}
		return paciente.tipoDocumento() == null
				? paciente.numeroDocumento()
				: paciente.tipoDocumento() + " " + paciente.numeroDocumento();
	}

	private static String nombreComercialDe(OfertaSnapshot oferta) {
		return oferta == null ? "(oferta no disponible)" : oferta.nombreComercial();
	}

	private static long exigirContexto(OperatingActor actor) {
		Long organizationId = actor.contextOrganizationId();
		if (organizationId == null) {
			// 403 y no 401: la credencial es valida, lo que falta es el contexto de trabajo.
			throw new AccessDeniedException("Se requiere contexto de organizacion");
		}
		return organizationId;
	}

	private ConsultorioSnapshot exigirSede(long organizationId, long consultorioId) {
		return consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
	}
}
