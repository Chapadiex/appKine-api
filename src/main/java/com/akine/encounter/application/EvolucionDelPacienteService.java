package com.akine.encounter.application;

import com.akine.clinical.spi.AccesoClinicoConcedido;
import com.akine.clinical.spi.AccesoClinicoDirectory;
import com.akine.clinical.spi.ActorClinico;
import com.akine.clinical.spi.CasoDeLaHistoriaSnapshot;
import com.akine.clinical.spi.CasoDetalleSnapshot;
import com.akine.clinical.spi.CasoDirectory;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.clinical.spi.HistoriaClinicaSnapshot;
import com.akine.encounter.domain.Asistencia;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.SesionMedicion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Caso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Comparacion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.SesionDeCaso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Toma;
import com.akine.encounter.domain.exception.CasoNoAsignableException;
import com.akine.encounter.domain.exception.ConsultorioNoAccesibleException;
import com.akine.encounter.domain.exception.EvolucionDeshabilitadaException;
import com.akine.encounter.domain.exception.HistoriaNoAccesibleException;
import com.akine.encounter.domain.port.SesionMedicionRepositoryPort;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La pestana Evolucion del paciente, mas alla de un caso: el resumen de todos los casos de la
 * historia en la sede y la comparacion de dos episodios.
 *
 * <h2>Orden, como la evolucion del caso</h2>
 *
 * <ol>
 *   <li>Pestana apagada ({@code akine.evolucion.paciente.enabled}) → 404 (D1).</li>
 *   <li>Sede, historia y casos de la organizacion del actor, o 404: un 403 confirmaria que existen.</li>
 *   <li>La puerta de la Historia Clinica: {@code hc:read} y relacion asistencial o justificacion.</li>
 *   <li>Pocas consultas agrupadas, calculo puro y auditoria sin texto clinico.</li>
 * </ol>
 *
 * <p>La transaccion no es de solo lectura porque audita, igual que {@link EvolucionDelCasoService}.
 */
@Service
public class EvolucionDelPacienteService {

	/** Sesiones de la historia que entran en el resumen: las mas recientes. */
	static final int TOPE_DE_SESIONES_DE_LA_HISTORIA = 2000;
	static final String EVENTO_RESUMEN = "EVOLUCION_DEL_PACIENTE_CONSULTADA";
	static final String EVENTO_COMPARACION = "EVOLUCION_EPISODIOS_COMPARADOS";
	private static final String ENTIDAD_HISTORIA = "HistoriaClinica";
	private static final String ENTIDAD_CASO = "CasoClinico";

	private final ConfiguracionDeEvolucion configuracion;
	private final AccesoClinicoDirectory accesoClinico;
	private final ConsultorioDirectory consultorios;
	private final HistoriaClinicaDirectory historias;
	private final CasoDirectory casos;
	private final SesionRepositoryPort sesiones;
	private final SesionMedicionRepositoryPort mediciones;
	private final ProfesionalesDeLaEvolucion nombres;
	private final AuditTrail auditTrail;
	private final Clock clock;

	@Autowired
	@SuppressWarnings("checkstyle:ParameterNumber")
	public EvolucionDelPacienteService(
			ConfiguracionDeEvolucion configuracion,
			AccesoClinicoDirectory accesoClinico,
			ConsultorioDirectory consultorios,
			HistoriaClinicaDirectory historias,
			CasoDirectory casos,
			SesionRepositoryPort sesiones,
			SesionMedicionRepositoryPort mediciones,
			ProfesionalesDeLaEvolucion nombres,
			AuditTrail auditTrail) {
		this(configuracion, accesoClinico, consultorios, historias, casos, sesiones, mediciones, nombres,
				auditTrail, Clock.systemUTC());
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	EvolucionDelPacienteService(
			ConfiguracionDeEvolucion configuracion,
			AccesoClinicoDirectory accesoClinico,
			ConsultorioDirectory consultorios,
			HistoriaClinicaDirectory historias,
			CasoDirectory casos,
			SesionRepositoryPort sesiones,
			SesionMedicionRepositoryPort mediciones,
			ProfesionalesDeLaEvolucion nombres,
			AuditTrail auditTrail,
			Clock clock) {
		this.configuracion = configuracion;
		this.accesoClinico = accesoClinico;
		this.consultorios = consultorios;
		this.historias = historias;
		this.casos = casos;
		this.sesiones = sesiones;
		this.mediciones = mediciones;
		this.nombres = nombres;
		this.auditTrail = auditTrail;
		this.clock = clock;
	}

	/** La comparacion y la zona de la sede, para dar las fechas. */
	public record ComparacionDeEpisodios(Comparacion comparacion, ZoneId zona) {
	}

	/** Un caso del resumen con los nombres ya resueltos. */
	public record CasoResumido(ResumenDeCaso resumen, String profesionalPrincipal) {
	}

	/**
	 * El resumen de todos los casos de la historia en la sede.
	 *
	 * @param zona la zona de la sede, para dar las fechas
	 */
	public record ResumenDeLaPersona(long historiaClinicaId, List<CasoResumido> casos, ZoneId zona) {

		public ResumenDeLaPersona {
			casos = casos == null ? List.of() : List.copyOf(casos);
		}
	}

	@Transactional
	public ResumenDeLaPersona resumen(
			OperatingActor actor, long consultorioId, long historiaClinicaId, String justificacion) {

		long organizationId = exigirPestana(actor);
		ZoneId zona = exigirSede(organizationId, consultorioId);
		HistoriaClinicaSnapshot historia = historias.findPorId(organizationId, historiaClinicaId)
				.orElseThrow(() -> new HistoriaNoAccesibleException(historiaClinicaId));
		AccesoClinicoConcedido acceso = exigirLectura(actor, organizationId, consultorioId, historia, justificacion);

		List<CasoDeLaHistoriaSnapshot> delaSede = casos.deLaHistoria(organizationId, historiaClinicaId).stream()
				.filter(c -> c.consultorioId() == consultorioId)
				.toList();
		List<Sesion> cerradas = delaSede.isEmpty() ? List.of()
				: sesiones.findCerradasConCasoDeHistoria(organizationId, historiaClinicaId,
						TOPE_DE_SESIONES_DE_LA_HISTORIA);
		List<SesionDeCaso> planas = planas(organizationId, cerradas);
		List<ResumenDeCaso> resumenes = EpisodiosDelPaciente.resumir(
				delaSede.stream().map(EvolucionDelPacienteService::caso).toList(), planas);
		ProfesionalesDeLaEvolucion.Profesionales conocidos = nombres.de(organizationId,
				resumenes.stream().map(ResumenDeCaso::profesionalPrincipal).toList());

		auditTrail.record(new AuditEntry(organizationId, consultorioId, actor.accountId(), EVENTO_RESUMEN,
				ENTIDAD_HISTORIA, historiaClinicaId, null, null,
				Map.of("casos", String.valueOf(resumenes.size()), "via", acceso.via()),
				acceso.justificacion(), AuditEvents.correlationId(), Instant.now(clock)));

		return new ResumenDeLaPersona(historiaClinicaId, resumenes.stream()
				.map(r -> new CasoResumido(r, r.profesionalPrincipal() == null ? null
						: conocidos.nombres().get(r.profesionalPrincipal())))
				.toList(), zona);
	}

	@Transactional
	public ComparacionDeEpisodios comparar(
			OperatingActor actor, long consultorioId, long casoId, long otroCasoId, String justificacion) {

		long organizationId = exigirPestana(actor);
		ZoneId zona = exigirSede(organizationId, consultorioId);
		CasoDetalleSnapshot actual = casos.detalle(organizationId, casoId)
				.orElseThrow(() -> new CasoNoAsignableException(casoId, CasoNoAsignableException.Motivo.NO_ACCESIBLE));
		HistoriaClinicaSnapshot historia = historias.findPorId(organizationId, actual.historiaClinicaId())
				.orElseThrow(() -> new CasoNoAsignableException(casoId, CasoNoAsignableException.Motivo.NO_ACCESIBLE));
		Map<Long, CasoDeLaHistoriaSnapshot> deLaHistoria = new HashMap<>();
		casos.deLaHistoria(organizationId, historia.id()).forEach(c -> deLaHistoria.put(c.id(), c));
		CasoDeLaHistoriaSnapshot este = deLaHistoria.get(casoId);
		CasoDeLaHistoriaSnapshot otro = deLaHistoria.get(otroCasoId);
		if (este == null || otro == null || casoId == otroCasoId
				|| este.consultorioId() != consultorioId || otro.consultorioId() != consultorioId) {
			throw new CasoNoAsignableException(otroCasoId, CasoNoAsignableException.Motivo.NO_ACCESIBLE);
		}
		AccesoClinicoConcedido acceso = exigirLectura(actor, organizationId, consultorioId, historia, justificacion);

		int tope = EvolucionDelCasoService.TOPE_DE_SESIONES;
		Comparacion comparacion = EpisodiosDelPaciente.comparar(
				caso(este), planas(organizationId, sesiones.findCerradasDelCaso(organizationId, casoId, tope)),
				caso(otro), planas(organizationId, sesiones.findCerradasDelCaso(organizationId, otroCasoId, tope)));

		auditTrail.record(new AuditEntry(organizationId, consultorioId, actor.accountId(), EVENTO_COMPARACION,
				ENTIDAD_CASO, casoId, null, null,
				Map.of("con", String.valueOf(otroCasoId), "via", acceso.via()),
				acceso.justificacion(), AuditEvents.correlationId(), Instant.now(clock)));
		return new ComparacionDeEpisodios(comparacion, zona);
	}

	// =================================================================================

	private long exigirPestana(OperatingActor actor) {
		if (!configuracion.pacienteHabilitada()) {
			throw new EvolucionDeshabilitadaException();
		}
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La evolucion del paciente requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}

	private ZoneId exigirSede(long organizationId, long consultorioId) {
		return ZonaDeSede.de(consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId)));
	}

	private AccesoClinicoConcedido exigirLectura(
			OperatingActor actor, long organizationId, long consultorioId, HistoriaClinicaSnapshot historia,
			String justificacion) {
		return accesoClinico.exigirLectura(
				new ActorClinico(actor.accountId(), actor.platformAdmin(), organizationId, consultorioId),
				historia.personaId(), justificacion, "Ver la evolucion del paciente");
	}

	private static Caso caso(CasoDeLaHistoriaSnapshot c) {
		return new Caso(c.id(), c.numeroCaso(), c.estado(), c.diagnosticoPresuntivo(), c.abiertoEn(),
				c.cerradoEn(), c.motivoCierre(), c.zona() == null ? null : c.zona().name(),
				c.lateralidad() == null ? null : c.lateralidad().name());
	}

	/** Las sesiones en tipos planos, con sus tomas numericas: una consulta para todas las tomas. */
	private List<SesionDeCaso> planas(long organizationId, Collection<Sesion> cerradas) {
		if (cerradas.isEmpty()) {
			return List.of();
		}
		Map<Long, List<Toma>> tomas = new HashMap<>();
		for (SesionMedicion fila : mediciones.listarDeSesiones(organizationId,
				cerradas.stream().map(Sesion::getId).toList())) {
			if (fila.getValorNumerico() == null || !fila.getDefinicionTipo().esNumerico()) {
				continue;
			}
			tomas.computeIfAbsent(fila.getSesionId(), k -> new ArrayList<>()).add(new Toma(
					fila.getDefinicionCodigo(), fila.getDefinicionNombre(), fila.getDefinicionUnidad(),
					fila.getLateralidad().name(), fila.getValorNumerico()));
		}
		return cerradas.stream()
				.map(s -> new SesionDeCaso(
						s.getCasoId(),
						s.getId(),
						s.getCerradaEn(),
						s.getAsistencia() != Asistencia.AUSENTE,
						s.getDolorEva(),
						s.getDolorZona(),
						s.getDolorLateralidad() == null ? null : s.getDolorLateralidad().name(),
						s.getProfesionalMembershipId(),
						tomas.getOrDefault(s.getId(), List.of())))
				.toList();
	}
}
