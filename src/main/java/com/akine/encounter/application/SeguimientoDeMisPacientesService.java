package com.akine.encounter.application;

import com.akine.clinical.spi.CasoDelEquipoSnapshot;
import com.akine.clinical.spi.CasoDirectory;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.clinical.spi.PlanVigenteDirectory;
import com.akine.clinical.spi.PlanVigenteSnapshot;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.DatosDelCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import com.akine.encounter.domain.evolucion.ReglasDeEvolucion;
import com.akine.encounter.domain.exception.ConsultorioNoAccesibleException;
import com.akine.encounter.domain.exception.EvolucionDeshabilitadaException;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.scheduling.spi.TurnoDelCasoSnapshot;
import com.akine.scheduling.spi.TurnosDelCasoDirectory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * El seguimiento de los pacientes de un profesional (asistente): sus casos ACTIVOS en la sede, con
 * las marcas de {@link MarcasDeSeguimiento}.
 *
 * <h2>Pocas consultas</h2>
 *
 * <p>No corre un analisis de M31 por caso. Lee agrupado lo que crece con los casos: el equipo
 * (una), las sesiones de todos los casos (una), sus mediciones y definiciones (dos), los turnos
 * (una), las personas (dos). Por caso quedan el plan vigente y las autorizaciones, que reusan el
 * calculo de avance del plan y el saldo de M17 sin duplicarlos. Despues aplica las mismas reglas
 * puras que la pestana: {@link ReglasDeEvolucion} y la lectura del caso.
 *
 * <h2>Acceso</h2>
 *
 * <p>Exige {@code hc:read}. Solo mira casos en cuyo equipo vigente esta quien pregunta: la relacion
 * asistencial esta dada por construccion. Audita una vez, sin texto clinico.
 */
@Service
public class SeguimientoDeMisPacientesService {

	/** Casos que entran en un seguimiento. */
	public static final int TOPE_DE_CASOS = 60;
	/** Sesiones por caso que entran en el calculo, las mas recientes: las mismas que el analisis. */
	static final int TOPE_DE_SESIONES_POR_CASO = EvolucionDelCasoService.TOPE_DE_SESIONES;
	static final String EVENTO = "SEGUIMIENTO_DE_PACIENTES_CONSULTADO";
	private static final String ENTIDAD = "CasoClinico";

	private final ConfiguracionDeEvolucion configuracion;
	private final PermissionGuard permisos;
	private final ConsultorioDirectory consultorios;
	private final ConsultorioMembershipDirectory memberships;
	private final CasoDirectory casos;
	private final HistoriaClinicaDirectory historias;
	private final PacienteDirectory pacientes;
	private final PlanVigenteDirectory planes;
	private final TurnosDelCasoDirectory turnos;
	private final SesionRepositoryPort sesiones;
	private final AnalizadorDelCaso analizador;
	private final LectorDelCaso lector;
	private final AuditTrail auditTrail;
	private final Clock clock;

	@Autowired
	@SuppressWarnings("checkstyle:ParameterNumber")
	public SeguimientoDeMisPacientesService(
			ConfiguracionDeEvolucion configuracion,
			PermissionGuard permisos,
			ConsultorioDirectory consultorios,
			ConsultorioMembershipDirectory memberships,
			CasoDirectory casos,
			HistoriaClinicaDirectory historias,
			PacienteDirectory pacientes,
			PlanVigenteDirectory planes,
			TurnosDelCasoDirectory turnos,
			SesionRepositoryPort sesiones,
			AnalizadorDelCaso analizador,
			LectorDelCaso lector,
			AuditTrail auditTrail) {
		this(configuracion, permisos, consultorios, memberships, casos, historias, pacientes, planes, turnos,
				sesiones, analizador, lector, auditTrail, Clock.systemUTC());
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	SeguimientoDeMisPacientesService(
			ConfiguracionDeEvolucion configuracion,
			PermissionGuard permisos,
			ConsultorioDirectory consultorios,
			ConsultorioMembershipDirectory memberships,
			CasoDirectory casos,
			HistoriaClinicaDirectory historias,
			PacienteDirectory pacientes,
			PlanVigenteDirectory planes,
			TurnosDelCasoDirectory turnos,
			SesionRepositoryPort sesiones,
			AnalizadorDelCaso analizador,
			LectorDelCaso lector,
			AuditTrail auditTrail,
			Clock clock) {
		this.configuracion = configuracion;
		this.permisos = permisos;
		this.consultorios = consultorios;
		this.memberships = memberships;
		this.casos = casos;
		this.historias = historias;
		this.pacientes = pacientes;
		this.planes = planes;
		this.turnos = turnos;
		this.sesiones = sesiones;
		this.analizador = analizador;
		this.lector = lector;
		this.auditTrail = auditTrail;
		this.clock = clock;
	}

	/**
	 * Un caso activo del profesional con lo que se lee de el.
	 *
	 * @param personaId {@code null} si la historia no se pudo resolver
	 * @param persona   apellido y nombre, o {@code null}
	 */
	public record CasoEnSeguimiento(
			long casoId,
			int numeroCaso,
			Long personaId,
			String persona,
			LocalDate abiertoEl,
			List<Marca> marcas,
			LecturaDelCaso lectura,
			AnalisisDeEvolucion analisis) {

		public CasoEnSeguimiento {
			marcas = List.copyOf(marcas);
		}
	}

	/**
	 * @param casos      todos los casos mirados, con o sin marcas, los abiertos mas recientemente primero
	 * @param recortado  habia mas de {@link #TOPE_DE_CASOS} casos activos
	 */
	public record Seguimiento(List<CasoEnSeguimiento> casos, boolean recortado, LocalDate hoy) {

		public Seguimiento {
			casos = List.copyOf(casos);
		}
	}

	@Transactional
	public Seguimiento seguimiento(OperatingActor actor, long consultorioId) {
		if (!configuracion.pacienteHabilitada()) {
			throw new EvolucionDeshabilitadaException();
		}
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("El seguimiento requiere un contexto de trabajo activo");
		}
		long organizationId = actor.contextOrganizationId();
		Instant ahora = Instant.now(clock);
		permisos.requirePermission(new PermissionQuery(actor.accountId(), "hc:read", organizationId,
				consultorioId, null, ahora));
		ZoneId zona = ZonaDeSede.de(consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId)));
		LocalDate hoy = LocalDate.now(clock.withZone(zona));

		List<Long> mias = memberships.findTodasDeLaCuenta(organizationId, actor.accountId()).stream()
				.filter(m -> m.cubreConsultorio(consultorioId))
				.map(ConsultorioMembershipSnapshot::membershipId)
				.toList();
		List<CasoDelEquipoSnapshot> leidos = casos.activosDelEquipo(organizationId, consultorioId, mias,
				TOPE_DE_CASOS + 1);
		boolean recortado = leidos.size() > TOPE_DE_CASOS;
		List<CasoDelEquipoSnapshot> activos = leidos.subList(0, Math.min(leidos.size(), TOPE_DE_CASOS));

		List<CasoEnSeguimiento> resultado = activos.isEmpty() ? List.of()
				: calcular(organizationId, activos, zona, hoy);

		auditTrail.record(new AuditEntry(organizationId, consultorioId, actor.accountId(), EVENTO, ENTIDAD,
				null, null, null,
				Map.of("casos", String.valueOf(resultado.size()),
						"marcados", String.valueOf(resultado.stream().filter(c -> !c.marcas().isEmpty()).count())),
				null, AuditEvents.correlationId(), ahora));
		return new Seguimiento(resultado, recortado, hoy);
	}

	private List<CasoEnSeguimiento> calcular(
			long organizationId, List<CasoDelEquipoSnapshot> activos, ZoneId zona, LocalDate hoy) {
		List<Long> casoIds = activos.stream().map(CasoDelEquipoSnapshot::id).toList();

		Map<Long, List<Sesion>> porCaso = new HashMap<>();
		for (Sesion sesion : sesiones.findCerradasDeCasos(organizationId, casoIds, TOPE_DE_SESIONES_POR_CASO)) {
			porCaso.computeIfAbsent(sesion.getCasoId(), k -> new ArrayList<>()).add(sesion);
		}
		// La consulta las trae de la mas reciente a la mas vieja; el calculo las quiere al reves.
		porCaso.values().forEach(Collections::reverse);
		Map<Long, List<DatosDelCaso.Medicion>> tomas = new LinkedHashMap<>();
		Map<Long, DatosDelCaso.Definicion> definiciones = analizador.medicionesYDefiniciones(organizationId,
				porCaso.values().stream().flatMap(List::stream).map(Sesion::getId).toList(), tomas);
		Map<Long, List<TurnoDelCasoSnapshot>> turnosPorCaso = turnos.deCasos(organizationId, casoIds);

		Map<Long, Long> personaDe = historias.personasDe(organizationId,
				activos.stream().map(CasoDelEquipoSnapshot::historiaClinicaId).distinct().toList());
		Map<Long, PacienteSnapshot> padron = pacientes.findAll(organizationId, personaDe.values());

		List<CasoEnSeguimiento> resultado = new ArrayList<>();
		for (CasoDelEquipoSnapshot caso : activos) {
			List<Sesion> cerradas = porCaso.getOrDefault(caso.id(), List.of());
			Optional<PlanVigenteSnapshot> plan = planes.delCaso(organizationId, caso.id());
			DatosDelCaso datos = AnalizadorDelCaso.datos(true, cerradas, plan.orElse(null),
					turnosPorCaso.getOrDefault(caso.id(), List.of()), zona, tomas, Map.of(), definiciones);
			AnalisisDeEvolucion analisis = ReglasDeEvolucion.analizar(datos, configuracion.umbrales(), hoy);
			Long personaId = personaDe.get(caso.historiaClinicaId());
			LecturaDelCaso lectura = lector.leerParaSeguimiento(organizationId, personaId == null ? 0L : personaId,
					caso.id(), datos, analisis, cerradas, plan, hoy);
			LocalDate abiertoEl = caso.abiertoEn() == null ? null : caso.abiertoEn().atZone(zona).toLocalDate();
			PacienteSnapshot paciente = personaId == null ? null : padron.get(personaId);
			resultado.add(new CasoEnSeguimiento(caso.id(), caso.numeroCaso(), personaId,
					paciente == null ? null : paciente.nombreCompleto(), abiertoEl,
					MarcasDeSeguimiento.de(lectura, analisis, abiertoEl, hoy), lectura, analisis));
		}
		return resultado;
	}
}
