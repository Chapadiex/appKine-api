package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.encounter.application.EvolucionDelCasoService;
import com.akine.encounter.application.EvolucionDelCasoView;
import com.akine.encounter.application.EvolucionDelPacienteService;
import com.akine.encounter.application.EvolucionDelPacienteService.CasoResumido;
import com.akine.encounter.application.EvolucionDelPacienteService.ResumenDeLaPersona;
import com.akine.encounter.application.OperatingActor;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ClaveParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code estado_del_paciente}: como viene una persona en sus casos de la sede activa, solo con
 * codigos, cifras y fechas (sin diagnostico, notas ni indicaciones). Reusa la pestana Evolucion del
 * paciente: {@link EvolucionDelPacienteService#resumen} para todos los casos y
 * {@link EvolucionDelCasoService#analizar} para los abiertos. Los dos exigen {@code hc:read} con
 * relacion asistencial o justificacion, y auditan.
 *
 * <p>Filas, una por cosa, con {@code tipo}:
 * <ul>
 *   <li>{@code CASO_ABIERTO}: problema y lado, dolor, asistencia, plan, autorizaciones, turno de hoy
 *       y "conmigo" (sesiones presentes atendidas por quien pregunta sobre el total).</li>
 *   <li>{@code MEDIDA}: una por serie de medicion de un caso abierto, con su lectura.</li>
 *   <li>{@code CASO_ANTERIOR}: los casos cerrados, con anio, estado y dolor de inicio y final. El
 *       motivo de cierre es texto libre y no viaja.</li>
 * </ul>
 */
@Component
class EstadoDelPacienteEnElAsistente implements HerramientaDelAgente {

	static final String NOMBRE = "estado_del_paciente";
	private static final String JUSTIFICACION = "Consulta al asistente";
	/** Casos abiertos que se analizan en una consulta. */
	static final int TOPE_DE_ABIERTOS = 5;
	private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

	private final EvolucionDelPacienteService paciente;
	private final EvolucionDelCasoService caso;
	private final HistoriaClinicaDirectory historias;
	private final ConsultorioMembershipDirectory memberships;
	private final PermissionEvaluator evaluador;
	private final ConfiguracionDeEvolucion configuracion;

	EstadoDelPacienteEnElAsistente(
			EvolucionDelPacienteService paciente,
			EvolucionDelCasoService caso,
			HistoriaClinicaDirectory historias,
			ConsultorioMembershipDirectory memberships,
			PermissionEvaluator evaluador,
			ConfiguracionDeEvolucion configuracion) {
		this.paciente = paciente;
		this.caso = caso;
		this.historias = historias;
		this.memberships = memberships;
		this.evaluador = evaluador;
		this.configuracion = configuracion;
	}

	@Override
	public String nombre() {
		return NOMBRE;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	@Override
	public String descripcion() {
		return "Cómo viene una persona en sus casos de la sede: dolor al inicio y hoy, medidas, asistencia y "
				+ "frecuencia contra el plan, sesión del plan, autorizaciones restantes, turno de hoy, sesiones "
				+ "con vos sobre el total y casos anteriores. Solo cifras, fechas y códigos: describe, no "
				+ "aconseja. Necesita persona_id; caso_id opcional para mirar un solo caso.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"persona_id\":{\"type\":\"integer\",\"description\":\"Id de la persona (paciente)\"},"
				+ "\"caso_id\":{\"type\":\"integer\",\"description\":\"Id de un caso de esa persona, si la pregunta es por uno\"}},"
				+ "\"required\":[\"persona_id\"]}";
	}

	@Override
	public boolean disponiblePara(ActorDelAsistente actor) {
		return configuracion.pacienteHabilitada() && actor.organizationId() != null
				&& actor.consultorioId() != null && concedido(actor);
	}

	@Override
	public ResultadoDeHerramienta ejecutar(
			ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		Long personaId = EntradaDeHerramienta.id(entrada, "persona_id");
		if (personaId == null) {
			throw new IllegalArgumentException("Falta 'persona_id'");
		}
		Long casoPedido = EntradaDeHerramienta.id(entrada, "caso_id");
		if (actor.organizationId() == null || actor.consultorioId() == null || !concedido(actor)) {
			return ResultadoDeHerramienta.denegado();
		}
		long organizationId = actor.organizationId();
		long sede = actor.consultorioId();
		String enlace = "/historia-clinica/personas/" + personaId + "/evolucion";
		OperatingActor operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), organizationId, sede);

		List<Long> historiaIds = historias.idsDePersona(organizationId, personaId);
		if (historiaIds.isEmpty()) {
			return new ResultadoDeHerramienta(List.of(), List.of("No encontré esa persona"), null, false);
		}
		try {
			List<CasoResumido> resumidos = new ArrayList<>();
			ZoneId zona = null;
			for (Long historiaId : historiaIds) {
				ResumenDeLaPersona resumen = paciente.resumen(operador, sede, historiaId, JUSTIFICACION);
				resumidos.addAll(resumen.casos());
				zona = resumen.zona();
			}
			if (casoPedido != null) {
				resumidos = resumidos.stream().filter(c -> c.resumen().caso().casoId() == casoPedido).toList();
				if (resumidos.isEmpty()) {
					return new ResultadoDeHerramienta(List.of(),
							List.of("Ese caso no es de esta persona en la sede activa"), enlace, false);
				}
			}
			if (resumidos.isEmpty()) {
				return new ResultadoDeHerramienta(List.of(),
						List.of("La persona no tiene casos en la sede activa"), enlace, false);
			}
			return filas(actor, operador, resumidos, zona, enlace, ctx.hoy());
		} catch (AccessDeniedException e) {
			return ResultadoDeHerramienta.denegado();
		}
	}

	private ResultadoDeHerramienta filas(
			ActorDelAsistente actor, OperatingActor operador, List<CasoResumido> resumidos, ZoneId zona,
			String enlace, LocalDate hoy) {
		Set<Long> mias = memberships.findTodasDeLaCuenta(actor.organizationId(), actor.accountId()).stream()
				.filter(m -> m.cubreConsultorio(actor.consultorioId()))
				.map(ConsultorioMembershipSnapshot::membershipId)
				.collect(Collectors.toSet());
		List<Map<String, Object>> abiertos = new ArrayList<>();
		List<Map<String, Object>> medidas = new ArrayList<>();
		List<Map<String, Object>> anteriores = new ArrayList<>();
		List<ResumenDeCaso> activos = resumidos.stream().map(CasoResumido::resumen)
				.filter(r -> "ACTIVO".equals(r.caso().estado())).toList();
		resumidos.stream().map(CasoResumido::resumen).filter(r -> !"ACTIVO".equals(r.caso().estado()))
				.forEach(r -> anteriores.add(anterior(r, zona)));
		List<String> avisos = activos.size() > TOPE_DE_ABIERTOS
				? List.of("Tiene " + activos.size() + " casos abiertos; muestro los primeros " + TOPE_DE_ABIERTOS)
				: List.of();
		for (ResumenDeCaso resumen : activos.subList(0, Math.min(activos.size(), TOPE_DE_ABIERTOS))) {
			EvolucionDelCasoView vista = caso.analizar(operador, actor.consultorioId(), resumen.caso().casoId(),
					JUSTIFICACION);
			abiertos.add(abierto(resumen, vista, mias, zona));
			if (vista.lectura() != null) {
				medidas.addAll(medidas(resumen.caso().casoId(), vista, hoy));
			}
		}
		List<Map<String, Object>> filas = new ArrayList<>(abiertos);
		filas.addAll(medidas);
		filas.addAll(anteriores);
		return new ResultadoDeHerramienta(filas, avisos, enlace, false);
	}

	private static Map<String, Object> abierto(
			ResumenDeCaso resumen, EvolucionDelCasoView vista, Set<Long> mias, ZoneId zona) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("tipo", "CASO_ABIERTO");
		fila.put("caso_id", resumen.caso().casoId());
		fila.put("numero_caso", resumen.caso().numeroCaso());
		LecturaDelCaso lectura = vista.lectura();
		fila.put("problema", lectura != null && lectura.problema() != null ? lectura.problema() : resumen.problema());
		fila.put("zona", lectura != null && lectura.zona() != null ? lectura.zona() : resumen.caso().zona());
		fila.put("lado", lectura != null && lectura.lateralidad() != null ? lectura.lateralidad() : resumen.lateralidad());
		fila.put("abierto_el", dia(resumen.caso().abiertoEn(), zona));
		AnalisisDeEvolucion analisis = vista.analisis();
		fila.put("sesiones_presentes", analisis.sesionesPresentes());
		if (lectura != null && lectura.cambioDelDolor() != null) {
			LecturaDelCaso.CambioDelDolor dolor = lectura.cambioDelDolor();
			fila.put("dolor_inicio", dolor.primero());
			fila.put("dolor_hoy", dolor.ultimo());
			fila.put("dolor_promedio_inicial", dolor.promedioInicial());
			fila.put("dolor_promedio_final", dolor.promedioFinal());
			fila.put("dolor_cambio", dolor.estado().name());
		}
		AnalisisDeEvolucion.Adherencia adherencia = analisis.indicadores().adherencia();
		if (adherencia != null) {
			fila.put("citas", adherencia.citas());
			fila.put("inasistencias", adherencia.inasistencias());
			fila.put("inasistencias_porcentaje", adherencia.porcentaje());
		}
		AnalisisDeEvolucion.Frecuencia frecuencia = analisis.indicadores().frecuencia();
		if (frecuencia != null) {
			fila.put("sesiones_por_semana", frecuencia.realPorSemana());
			fila.put("sesiones_por_semana_del_plan", frecuencia.planificadaPorSemana());
		}
		if (lectura != null) {
			cifrasDeHoy(fila, lectura);
			conmigo(fila, lectura, mias);
		}
		return fila;
	}

	private static void cifrasDeHoy(Map<String, Object> fila, LecturaDelCaso lectura) {
		ItemParaHoy plan = MarcasDeSeguimiento.item(lectura, ClaveParaHoy.SESION_DEL_PLAN);
		fila.put("plan_activo", plan != null && plan.valor() != null);
		if (plan != null && plan.valor() != null) {
			fila.put("sesion_del_plan", plan.valor());
			fila.put("sesiones_del_plan", plan.total());
		}
		fila.put("autorizaciones_restantes", MarcasDeSeguimiento.autorizacionesRestantes(lectura));
		fila.put("reevaluacion_pendiente", MarcasDeSeguimiento.item(lectura, ClaveParaHoy.REEVALUAR) != null);
		ItemParaHoy turno = MarcasDeSeguimiento.item(lectura, ClaveParaHoy.TURNO_HOY);
		fila.put("turno_hoy", turno != null);
		if (turno != null) {
			fila.put("turno_hoy_hora", turno.hora() == null ? null : turno.hora().format(HORA));
			fila.put("turno_hoy_con_vos", turno.conElActor());
		}
	}

	/** Las sesiones presentes que atendio quien pregunta, sobre las presentes del caso, y la ultima. */
	private static void conmigo(Map<String, Object> fila, LecturaDelCaso lectura, Set<Long> mias) {
		List<SesionLeida> presentes = lectura.sesiones().stream().filter(SesionLeida::presente).toList();
		List<SesionLeida> conmigo = presentes.stream()
				.filter(s -> s.profesionalId() != null && mias.contains(s.profesionalId()))
				.toList();
		fila.put("sesiones_conmigo", conmigo.size());
		fila.put("sesiones_del_caso", presentes.size());
		fila.put("ultima_conmigo", conmigo.isEmpty() ? null : conmigo.getLast().fecha().toString());
	}

	/**
	 * Una fila por medida del catalogo (con su meta, si el caso la tiene) y una por actividad del
	 * caso ({@code actividad=true}, de 0 a 10, mejora al subir). Solo nombres, cifras y fechas.
	 */
	private static List<Map<String, Object>> medidas(long casoId, EvolucionDelCasoView vista, LocalDate hoy) {
		Map<String, AnalisisDeEvolucion.SerieDeMedicion> series = new LinkedHashMap<>();
		vista.analisis().indicadores().mediciones()
				.forEach(s -> series.put(s.definicionId() + "|" + s.lateralidad(), s));
		List<Map<String, Object>> filas = new ArrayList<>();
		for (LecturaDelCaso.LecturaDeMedida medida : vista.lectura().medidas()) {
			AnalisisDeEvolucion.SerieDeMedicion serie = series.get(medida.definicionId() + "|" + medida.lateralidad());
			Map<String, Object> fila = medida(casoId, false, medida, serie == null ? null : serie.unidad(),
					serie == null ? null : serie.serie());
			fila.put("grupo", medida.grupo());
			LecturaDelCaso.MetaDeMedida meta = medida.meta();
			if (meta != null) {
				fila.put("meta_valor", meta.valor());
				fila.put("meta_fecha", fecha(meta.fechaObjetivo()));
				fila.put("meta_faltan", faltan(meta.valor(), serie));
				fila.put("meta_dias_restantes", meta.fechaObjetivo() == null ? null
						: (int) java.time.temporal.ChronoUnit.DAYS.between(hoy, meta.fechaObjetivo()));
			}
			filas.add(fila);
		}
		for (LecturaDelCaso.ActividadLeida actividad : vista.lectura().actividades()) {
			Map<String, Object> fila = medida(casoId, true, actividad.lectura(), "/10", actividad.serie());
			fila.put("medida", actividad.nombre());
			filas.add(fila);
		}
		return filas;
	}

	private static Map<String, Object> medida(
			long casoId, boolean actividad, LecturaDelCaso.LecturaDeMedida medida, String unidad,
			AnalisisDeEvolucion.Serie serie) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("tipo", "MEDIDA");
		fila.put("caso_id", casoId);
		fila.put("actividad", actividad);
		fila.put("medida", medida.nombre());
		fila.put("lado", medida.lateralidad());
		fila.put("unidad", unidad);
		fila.put("valor_inicial", serie == null ? null : serie.primero());
		fila.put("valor_final", serie == null ? null : serie.ultimo());
		fila.put("lectura", medida.estado() == null ? null : medida.estado().name());
		fila.put("primera_toma", fecha(medida.primeraFecha()));
		fila.put("ultima_toma", fecha(medida.ultimaFecha()));
		fila.put("sesiones_desde_ultima_toma", medida.sesionesDesdeUltima());
		return fila;
	}

	/**
	 * Cuanto le falta al ultimo valor para llegar a la meta, en el sentido en que mejora la medida;
	 * 0 si ya llego. Sin sentido de mejora o sin valores, {@code null}.
	 */
	static java.math.BigDecimal faltan(java.math.BigDecimal meta, AnalisisDeEvolucion.SerieDeMedicion serie) {
		if (meta == null || serie == null || serie.serie().ultimo() == null || serie.mejoraCuando() == null) {
			return null;
		}
		java.math.BigDecimal diferencia = "BAJA".equals(serie.mejoraCuando())
				? serie.serie().ultimo().subtract(meta) : meta.subtract(serie.serie().ultimo());
		return diferencia.signum() < 0 ? java.math.BigDecimal.ZERO : diferencia;
	}

	private static Map<String, Object> anterior(ResumenDeCaso resumen, ZoneId zona) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("tipo", "CASO_ANTERIOR");
		fila.put("caso_id", resumen.caso().casoId());
		fila.put("numero_caso", resumen.caso().numeroCaso());
		fila.put("problema", resumen.problema());
		fila.put("zona", resumen.caso().zona());
		fila.put("lado", resumen.lateralidad());
		Instant abierto = resumen.caso().abiertoEn();
		fila.put("anio", abierto == null || zona == null ? null : abierto.atZone(zona).getYear());
		fila.put("estado_caso", resumen.caso().estado());
		fila.put("abierto_el", dia(abierto, zona));
		fila.put("cerrado_el", dia(resumen.caso().cerradoEn(), zona));
		fila.put("sesiones_presentes", resumen.sesiones());
		fila.put("dolor_inicio", resumen.dolorInicial());
		fila.put("dolor_final", resumen.dolorFinal());
		return fila;
	}

	private static String dia(Instant instante, ZoneId zona) {
		return instante == null || zona == null ? null : instante.atZone(zona).toLocalDate().toString();
	}

	private static String fecha(LocalDate fecha) {
		return fecha == null ? null : fecha.toString();
	}

	private boolean concedido(ActorDelAsistente actor) {
		return evaluador.evaluate(new PermissionQuery(actor.accountId(), "hc:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now())).granted();
	}
}
