package com.akine.portal.application;

import com.akine.activity.spi.ActividadDePersona;
import com.akine.clinical.spi.ContextoClinicoDeAgenda;
import com.akine.clinical.spi.ContextoClinicoDeAgenda.CasoAgendable;
import com.akine.clinical.spi.ContextoClinicoDeAgenda.PlanAgendable;
import com.akine.organization.spi.OrganizationDirectory;
import com.akine.organization.spi.OrganizationSnapshot;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.portal.application.TitularDelPortal.Titular;
import com.akine.portal.application.TurnosDelPortalService.Cuando;
import com.akine.portal.application.TurnosDelPortalService.TurnoDelPortal;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tratamiento, clases e inicio del portal (diseno §5.5).
 *
 * <p><b>El tratamiento son conteos y estado, nunca contenido clinico</b>: ni diagnostico, ni
 * objetivos, ni notas. Por eso no pide justificacion de acceso; la consulta se audita igual, como
 * lectura del propio titular.
 */
@Service
public class TratamientoYClasesDelPortalService {

	private final TitularDelPortal titular;
	private final ContextoClinicoDeAgenda contextoClinico;
	private final ActividadDePersona actividad;
	private final TurnosDelPortalService turnos;
	private final OrganizationDirectory organizaciones;
	private final AuditTrail auditTrail;
	private final com.akine.organization.spi.ZonaDeOrganizacion zonas;

	public TratamientoYClasesDelPortalService(TitularDelPortal titular, ContextoClinicoDeAgenda contextoClinico,
			ActividadDePersona actividad, TurnosDelPortalService turnos, OrganizationDirectory organizaciones,
			AuditTrail auditTrail, com.akine.organization.spi.ZonaDeOrganizacion zonas) {
		this.zonas = zonas;
		this.titular = titular;
		this.contextoClinico = contextoClinico;
		this.actividad = actividad;
		this.turnos = turnos;
		this.organizaciones = organizaciones;
		this.auditTrail = auditTrail;
	}

	public record ServicioDelPlan(String nombre, int realizadas, int planificadas) {
	}

	public record TratamientoDelPortal(int numeroCaso, String estado, List<ServicioDelPlan> servicios,
			TurnoDelPortal proximoTurno) {
	}

	public record ClasesDelPortal(List<ActividadDePersona.InscripcionDePersona> inscripciones,
			List<ActividadDePersona.AsistenciaDePersona> asistencias, List<ActividadDePersona.PaseDePersona> pases) {
	}

	public record InicioDelPortal(String nombre, String centro, TurnoDelPortal proximoTurno,
			List<TratamientoDelPortal> tratamientos, ActividadDePersona.InscripcionDePersona proximaClase,
			int creditosVigentes, int anticipacionMinimaHoras, int cancelacionHastaHoras, int maxTurnosFuturos,
			int diasHaciaAdelante) {
	}

	/** Con transaccion de escritura: la auditoria se escribe en la misma transaccion que la lectura. */
	@org.springframework.transaction.annotation.Transactional
	public List<TratamientoDelPortal> tratamientos(OperatingActor actor) {
		Titular t = titular.exigir(actor);
		List<TratamientoDelPortal> resultado = tratamientos(t, turnos.listar(t, Cuando.PROXIMOS, Instant.now()));
		auditTrail.record(new AuditEntry(t.organizationId(), null, t.accountId(),
				AuditEvents.PORTAL_TRATAMIENTO_CONSULTADO, AuditEvents.ENTITY_PERSONA, t.personaId(), null, null,
				Map.of("casos", String.valueOf(resultado.size())), null, AuditEvents.correlationId(), Instant.now()));
		return resultado;
	}

	public ClasesDelPortal clases(OperatingActor actor) {
		return clases(titular.exigir(actor), Instant.now());
	}

	public InicioDelPortal inicio(OperatingActor actor) {
		Titular t = titular.exigir(actor);
		Instant ahora = Instant.now();
		List<TurnoDelPortal> proximos = turnos.listar(t, Cuando.PROXIMOS, ahora);
		ClasesDelPortal clases = clases(t, ahora);
		int creditos = clases.pases().stream().filter(ActividadDePersona.PaseDePersona::vigente)
				.mapToInt(ActividadDePersona.PaseDePersona::creditosDisponibles).sum();
		String centro = organizaciones.find(t.organizationId()).map(OrganizationSnapshot::name).orElse(null);
		return new InicioDelPortal(t.paciente().nombre(), centro, proximos.isEmpty() ? null : proximos.getFirst(),
				tratamientos(t, proximos), clases.inscripciones().isEmpty() ? null : clases.inscripciones().getFirst(),
				creditos, t.politica().getAnticipacionMinimaHoras(), t.politica().getCancelacionHastaHoras(),
				t.politica().getMaxTurnosFuturos(), t.politica().getDiasHaciaAdelante());
	}

	// =================================================================================

	private List<TratamientoDelPortal> tratamientos(Titular t, List<TurnoDelPortal> proximos) {
		return contextoClinico.casosActivosDe(t.organizationId(), t.personaId()).stream()
				.filter(CasoAgendable::activo)
				.map(caso -> {
					List<ServicioDelPlan> servicios = caso.planes().stream()
							.filter(PlanAgendable::activo)
							.findFirst()
							.map(plan -> plan.items().stream()
									.map(i -> new ServicioDelPlan(i.ofertaNombre(), i.realizadas(), i.planificadas()))
									.toList())
							.orElse(List.of());
					Optional<TurnoDelPortal> proximo = proximos.stream()
							.filter(x -> x.turno().casoId() != null && x.turno().casoId() == caso.casoId())
							.findFirst();
					return new TratamientoDelPortal(caso.numeroCaso(), "EN_CURSO", servicios, proximo.orElse(null));
				})
				.toList();
	}

	private ClasesDelPortal clases(Titular t, Instant ahora) {
		return new ClasesDelPortal(
				actividad.inscripcionesVigentes(t.organizationId(), t.personaId(), ahora),
				actividad.asistencias(t.organizationId(), t.personaId(), ahora.minus(Duration.ofDays(90)), ahora),
				actividad.pases(t.organizationId(), t.personaId(), LocalDate.ofInstant(ahora, zonas.de(t.organizationId()))));
	}
}
