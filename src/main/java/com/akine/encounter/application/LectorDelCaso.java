package com.akine.encounter.application;

import com.akine.clinical.spi.ActividadDelCasoSnapshot;
import com.akine.clinical.spi.ActividadesDelCasoDirectory;
import com.akine.clinical.spi.AdjuntoDeLaHistoriaSnapshot;
import com.akine.clinical.spi.AdjuntosDeLaHistoria;
import com.akine.clinical.spi.AutorizacionesDelCaso;
import com.akine.clinical.spi.CasoDetalleSnapshot;
import com.akine.clinical.spi.MetasDelCasoDirectory;
import com.akine.clinical.spi.PlanVigenteDirectory;
import com.akine.clinical.spi.PlanVigenteSnapshot;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.ValorDeActividadEnSesion;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.DatosDelCaso;
import com.akine.encounter.domain.evolucion.DatosDeLectura;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.ReglasDeLectura;
import com.akine.encounter.domain.port.SesionActividadRepositoryPort;
import com.akine.person.spi.AutorizacionDirectory;
import com.akine.person.spi.AutorizacionSnapshot;
import com.akine.person.spi.DatosDeLiquidacionDirectory;
import com.akine.scheduling.spi.TurnoDelCasoSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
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
 * (dos), versiones del plan, autorizaciones (una por autorizacion atada al caso, que son pocas, y
 * una para el nombre de sus coberturas), adjuntos, metas, actividades y sus valores.
 */
@Component
class LectorDelCaso {

	private final ConfiguracionDeEvolucion configuracion;
	private final ProfesionalesDeLaEvolucion nombres;
	private final PlanVigenteDirectory planes;
	private final AutorizacionesDelCaso autorizacionesDelCaso;
	private final AutorizacionDirectory autorizaciones;
	private final AdjuntosDeLaHistoria adjuntos;
	private final DatosDeLiquidacionDirectory coberturas;
	private final MetasDelCasoDirectory metas;
	private final ActividadesDelCasoDirectory actividades;
	private final SesionActividadRepositoryPort valoresDeActividades;

	@SuppressWarnings("checkstyle:ParameterNumber")
	LectorDelCaso(
			ConfiguracionDeEvolucion configuracion,
			ProfesionalesDeLaEvolucion nombres,
			PlanVigenteDirectory planes,
			AutorizacionesDelCaso autorizacionesDelCaso,
			AutorizacionDirectory autorizaciones,
			AdjuntosDeLaHistoria adjuntos,
			DatosDeLiquidacionDirectory coberturas,
			MetasDelCasoDirectory metas,
			ActividadesDelCasoDirectory actividades,
			SesionActividadRepositoryPort valoresDeActividades) {
		this.configuracion = configuracion;
		this.nombres = nombres;
		this.planes = planes;
		this.autorizacionesDelCaso = autorizacionesDelCaso;
		this.autorizaciones = autorizaciones;
		this.adjuntos = adjuntos;
		this.coberturas = coberturas;
		this.metas = metas;
		this.actividades = actividades;
		this.valoresDeActividades = valoresDeActividades;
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
		Integer planificadas = planificadas(calculo.plan());

		List<DatosDeLectura.Autorizacion> delCaso =
				autorizacionesDelCaso(organizationId, calculo.historia().personaId(), casoId, calculo.hoy());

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
				delCaso, nuevos, turnos)
				.conSeguimiento(zonaDelCaso(calculo.caso()), metasDelCaso(organizationId, casoId),
						actividadesDelCaso(organizationId, casoId));
		return ReglasDeLectura.leer(calculo.datos(), extra, calculo.analisis(), configuracion.umbrales(),
				calculo.hoy());
	}

	/**
	 * La lectura para el seguimiento del asistente: la misma regla, sin nombres, versiones del plan,
	 * adjuntos ni turnos con hora (que el seguimiento no muestra). Lee solo las autorizaciones del caso.
	 */
	@SuppressWarnings("checkstyle:ParameterNumber")
	LecturaDelCaso leerParaSeguimiento(
			long organizationId,
			long personaId,
			long casoId,
			DatosDelCaso datos,
			AnalisisDeEvolucion analisis,
			List<Sesion> cerradas,
			Optional<PlanVigenteSnapshot> plan,
			LocalDate hoy) {
		Map<Long, DatosDeLectura.SesionAmpliada> porSesion = new HashMap<>();
		for (Sesion sesion : cerradas) {
			porSesion.put(sesion.getId(), new DatosDeLectura.SesionAmpliada(sesion.getNumeroEnCaso(),
					sesion.getProfesionalMembershipId(),
					sesion.getDolorLateralidad() == null ? null : sesion.getDolorLateralidad().name(), null, null));
		}
		DatosDeLectura extra = new DatosDeLectura(porSesion, Map.of(), List.of(), planificadas(plan),
				autorizacionesDelCaso(organizationId, personaId, casoId, hoy), List.of(), List.of());
		return ReglasDeLectura.leer(datos, extra, analisis, configuracion.umbrales(), hoy);
	}

	private static Integer planificadas(Optional<PlanVigenteSnapshot> plan) {
		return plan.map(p -> p.items().stream().mapToInt(PlanVigenteSnapshot.ItemDelPlan::planificadas).sum())
				.orElse(null);
	}

	/**
	 * Las autorizaciones del caso que habilitan o se agotaron, con el nombre del financiador de su
	 * cobertura ("OSDE"). Sin nombre a mano, el texto cuenta sesiones ("Quedan 2 sesiones autorizadas").
	 */
	private List<DatosDeLectura.Autorizacion> autorizacionesDelCaso(
			long organizationId, long personaId, long casoId, LocalDate hoy) {
		List<AutorizacionSnapshot> vigentes = new ArrayList<>();
		for (Long autorizacionId : autorizacionesDelCaso.delCaso(organizationId, casoId)) {
			Optional<AutorizacionSnapshot> autorizacion = autorizaciones.find(organizationId, personaId,
					autorizacionId, hoy);
			autorizacion
					.filter(a -> a.habilita() || "AGOTADA".equals(a.motivoNoElegible()))
					.ifPresent(vigentes::add);
		}
		if (vigentes.isEmpty()) {
			return List.of();
		}
		Map<Long, DatosDeLiquidacionDirectory.CoberturaDeLiquidacion> deLasCoberturas = coberturas.coberturas(
				organizationId, vigentes.stream().map(AutorizacionSnapshot::coberturaId).distinct().toList());
		return vigentes.stream()
				.map(a -> {
					DatosDeLiquidacionDirectory.CoberturaDeLiquidacion cobertura = deLasCoberturas.get(a.coberturaId());
					return new DatosDeLectura.Autorizacion(cobertura == null ? null : cobertura.financiadorNombre(),
							a.saldo());
				})
				.toList();
	}

	private static DatosDeLectura.ZonaDelCaso zonaDelCaso(CasoDetalleSnapshot caso) {
		if (caso.zona() == null) {
			return null;
		}
		return new DatosDeLectura.ZonaDelCaso(caso.zona().name(),
				caso.lateralidad() == null ? null : caso.lateralidad().name());
	}

	private List<DatosDeLectura.Meta> metasDelCaso(long organizationId, long casoId) {
		return metas.vivasDelCaso(organizationId, casoId).stream()
				.map(m -> new DatosDeLectura.Meta(m.definicionId(),
						m.lateralidad() == null ? null : m.lateralidad().name(), m.valor(), m.fechaObjetivo()))
				.toList();
	}

	/** Las actividades del caso, vivas y sacadas, con sus valores en las sesiones cerradas. */
	private List<DatosDeLectura.Actividad> actividadesDelCaso(long organizationId, long casoId) {
		List<ActividadDelCasoSnapshot> delCaso = actividades.delCaso(organizationId, casoId);
		if (delCaso.isEmpty()) {
			return List.of();
		}
		Map<Long, Map<Long, Integer>> valores = new HashMap<>();
		for (ValorDeActividadEnSesion valor : valoresDeActividades.serieDelCaso(organizationId, casoId)) {
			valores.computeIfAbsent(valor.actividadId(), k -> new HashMap<>()).put(valor.sesionId(), valor.valor());
		}
		return delCaso.stream()
				.map(a -> new DatosDeLectura.Actividad(a.id(), a.nombre(), a.orden(),
						valores.getOrDefault(a.id(), Map.of())))
				.toList();
	}
}
