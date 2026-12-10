package com.akine.encounter.application;

import com.akine.clinical.spi.AdjuntoDeLaHistoriaSnapshot;
import com.akine.clinical.spi.AdjuntosDeLaHistoria;
import com.akine.clinical.spi.AutorizacionesDelCaso;
import com.akine.clinical.spi.PlanVigenteDirectory;
import com.akine.clinical.spi.PlanVigenteSnapshot;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.DatosDeLectura;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.ReglasDeLectura;
import com.akine.person.spi.AutorizacionDirectory;
import com.akine.person.spi.AutorizacionSnapshot;
import com.akine.scheduling.spi.TurnoDelCasoSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Lee lo que la pestana Evolucion del paciente necesita ademas del analisis de M31 y arma la
 * lectura con {@link ReglasDeLectura}. No autoriza ni audita: lo llama
 * {@link EvolucionDelCasoService} despues de exigir el acceso clinico.
 *
 * <p>Una cantidad fija de consultas, sin importar cuantas sesiones tenga el caso: profesionales
 * (dos), versiones del plan, autorizaciones (una por autorizacion atada al caso, que son pocas) y
 * adjuntos.
 */
@Component
class LectorDelCaso {

	private final ConfiguracionDeEvolucion configuracion;
	private final ProfesionalesDeLaEvolucion nombres;
	private final PlanVigenteDirectory planes;
	private final AutorizacionesDelCaso autorizacionesDelCaso;
	private final AutorizacionDirectory autorizaciones;
	private final AdjuntosDeLaHistoria adjuntos;

	LectorDelCaso(
			ConfiguracionDeEvolucion configuracion,
			ProfesionalesDeLaEvolucion nombres,
			PlanVigenteDirectory planes,
			AutorizacionesDelCaso autorizacionesDelCaso,
			AutorizacionDirectory autorizaciones,
			AdjuntosDeLaHistoria adjuntos) {
		this.configuracion = configuracion;
		this.nombres = nombres;
		this.planes = planes;
		this.autorizacionesDelCaso = autorizacionesDelCaso;
		this.autorizaciones = autorizaciones;
		this.adjuntos = adjuntos;
	}

	LecturaDelCaso leer(CasoAnalizado calculo, long actorAccountId, Instant ahora) {
		long organizationId = calculo.sede().organizationId();
		long casoId = calculo.caso().id();
		ZoneId zona = calculo.zona();

		Map<Long, DatosDeLectura.SesionAmpliada> porSesion = new HashMap<>();
		Set<Long> profesionales = new LinkedHashSet<>();
		for (Sesion sesion : calculo.cerradas()) {
			porSesion.put(sesion.getId(), new DatosDeLectura.SesionAmpliada(
					sesion.getNumeroEnCaso(),
					sesion.getProfesionalMembershipId(),
					sesion.getDolorLateralidad() == null ? null : sesion.getDolorLateralidad().name(),
					sesion.getIndicaciones(),
					sesion.getNotaDeCierre()));
			profesionales.add(sesion.getProfesionalMembershipId());
		}
		calculo.turnos().forEach(t -> profesionales.add(t.profesionalMembershipId()));
		ProfesionalesDeLaEvolucion.Profesionales conocidos = nombres.de(organizationId, profesionales);

		List<DatosDeLectura.VersionDelPlan> versiones = planes.versionesDelCaso(organizationId, casoId).stream()
				.map(v -> new DatosDeLectura.VersionDelPlan(v.numeroVersion(),
						v.registradaEn().atZone(zona).toLocalDate(), v.frecuenciaSemanal(), v.duracionSemanas(),
						v.motivoModificacion()))
				.toList();
		Integer planificadas = calculo.plan()
				.map(p -> p.items().stream().mapToInt(PlanVigenteSnapshot.ItemDelPlan::planificadas).sum())
				.orElse(null);

		List<DatosDeLectura.Autorizacion> delCaso = new ArrayList<>();
		for (Long autorizacionId : autorizacionesDelCaso.delCaso(organizationId, casoId)) {
			Optional<AutorizacionSnapshot> autorizacion = autorizaciones.find(organizationId,
					calculo.historia().personaId(), autorizacionId, calculo.hoy());
			autorizacion
					.filter(a -> a.habilita() || "AGOTADA".equals(a.motivoNoElegible()))
					// El nombre de la cobertura no esta a mano desde aca: el texto dice "Autorización".
					.ifPresent(a -> delCaso.add(new DatosDeLectura.Autorizacion(null, a.saldo())));
		}

		List<DatosDeLectura.Adjunto> nuevos = List.of();
		if (!calculo.cerradas().isEmpty()) {
			Instant desde = calculo.cerradas().getLast().getCerradaEn();
			nuevos = adjuntos.subidosEntre(organizationId, calculo.historia().id(), desde, ahora).stream()
					.map((AdjuntoDeLaHistoriaSnapshot a) -> new DatosDeLectura.Adjunto(
							a.subidoEn().atZone(zona).toLocalDate(), a.subidoEn(), a.titulo(), a.declarado()))
					.toList();
		}

		List<DatosDeLectura.TurnoAgendado> turnos = calculo.turnos().stream()
				.map((TurnoDelCasoSnapshot t) -> {
					ZonedDateTime inicio = t.inicio().atZone(zona);
					return new DatosDeLectura.TurnoAgendado(inicio.toLocalDate(), inicio.toLocalTime(), t.estado(),
							t.profesionalMembershipId() == null ? null
									: conocidos.nombres().get(t.profesionalMembershipId()),
							conocidos.esLaCuenta(t.profesionalMembershipId(), actorAccountId));
				})
				.toList();

		DatosDeLectura extra = new DatosDeLectura(porSesion, conocidos.nombres(), versiones, planificadas,
				delCaso, nuevos, turnos);
		return ReglasDeLectura.leer(calculo.datos(), extra, calculo.analisis(), configuracion.umbrales(),
				calculo.hoy());
	}
}
