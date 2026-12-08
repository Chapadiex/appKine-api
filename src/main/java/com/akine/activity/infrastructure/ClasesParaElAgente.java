package com.akine.activity.infrastructure;

import com.akine.activity.application.AsistenciaService;
import com.akine.activity.application.ClaseService;
import com.akine.activity.application.ClaseView;
import com.akine.activity.application.DetalleOperativoView;
import com.akine.activity.application.OperatingActor;
import com.akine.activity.application.ParticipanteOperativoView;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code clases}: clases de la sede en un periodo y, si son pocas, quienes asistieron. Misma resolucion de
 * titulo contra las clases reales (ver {@link #elegir}); exige {@code inscripcion:read}.
 */
@Component
class ClasesParaElAgente implements HerramientaDelAgente {

	static final int TOPE = 30;
	/** Hasta cuantas clases se pide el detalle: cada detalle es una lectura propia con su permiso. */
	static final int MAX_CLASES = 3;
	static final int MAX_PARTICIPANTES = 200;
	static final String ENLACE = "/asistencia";
	private static final Pattern ESPACIOS = Pattern.compile("\\s+");
	private static final String FECHA = "{\"type\":\"string\",\"description\":\"%s (YYYY-MM-DD o hoy, ayer, "
			+ "esta_semana, semana_pasada, este_mes, mes_pasado)\"}";

	private final PermissionEvaluator evaluador;
	private final ClaseService clases;
	private final AsistenciaService asistencias;
	private final InscripcionClaseRepository inscripciones;

	ClasesParaElAgente(ClaseService clases, AsistenciaService asistencias, PermissionEvaluator evaluador,
			InscripcionClaseRepository inscripciones) {
		this.inscripciones = inscripciones;
		this.clases = clases;
		this.evaluador = evaluador;
		this.asistencias = asistencias;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	@Override
	public String nombre() {
		return "clases";
	}

	@Override
	public String descripcion() {
		return "Consulta clases de la sede, participantes o asistencia, incluso por persona. "
				+ "No consulta datos clínicos ni cobros.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"actividad\":{\"type\":\"string\"},\"persona_id\":{\"type\":\"integer\",\"minimum\":1},"
				+ "\"incluir\":{\"type\":\"string\",\"enum\":[\"clases\",\"participantes\",\"asistencia\"]},"
				+ "\"desde\":" + FECHA.formatted("Primer dia del periodo") + ","
				+ "\"hasta\":" + FECHA.formatted("Ultimo dia del periodo, inclusive") + "}}";
	}

	@Override
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
			ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null)
			return ResultadoDeHerramienta.denegado();
		Long persona = EntradaDeHerramienta.id(entrada, "persona_id");
		var decision = evaluador.evaluate(new PermissionQuery(actor.accountId(), "clase:read",
				actor.organizationId(), actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || (persona != null && (decision.limitadaAActividadPropia()
				|| "OWN".equals(decision.grantedByScope()) || decision.viaSupportAccess())))
			return ResultadoDeHerramienta.denegado();
		String incluir = EntradaDeHerramienta.texto(entrada, "incluir");
		if (incluir != null && !List.of("clases", "participantes", "asistencia").contains(incluir))
			throw new IllegalArgumentException("Valor de incluir no reconocido");
		boolean detalle = persona != null || !"clases".equals(incluir);
		if (detalle) {
			var permiso = evaluador.evaluate(new PermissionQuery(actor.accountId(), "inscripcion:read",
					actor.organizationId(), actor.consultorioId(), null, Instant.now()));
			if (!permiso.granted() || (persona != null && (permiso.limitadaAActividadPropia()
					|| "OWN".equals(permiso.grantedByScope()) || permiso.viaSupportAccess())))
				return ResultadoDeHerramienta.denegado();
		}
		Periodo defecto = persona == null ? Periodo.delDia(ctx.hoy())
				: new Periodo(ctx.hoy().minusDays(30), ctx.hoy().plusDays(7));
		Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, defecto);
		String actividad = EntradaDeHerramienta.texto(entrada, "actividad");
		OperatingActor operador = new OperatingActor(actor.accountId(), actor.platformAdmin(),
				actor.organizationId(), actor.consultorioId());
		List<ClaseView> delPeriodo = clases.listar(operador, actor.consultorioId(),
				periodo.desdeInstante(ctx.zona()), periodo.hastaInstante(ctx.zona()));
		List<ClaseView> candidatas = actividad == null
				? delPeriodo.stream().sorted(Comparator.comparing(ClaseView::inicio)).toList()
				: elegir(delPeriodo, actividad, ctx.pregunta() == null ? actividad : ctx.pregunta(), Instant.now());
		List<String> advertencias = new ArrayList<>();
		advertencias.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		List<Map<String, Object>> filas = new ArrayList<>();
		if (persona != null && !candidatas.isEmpty()) {
			var resultados = inscripciones.asistenciasDePersona(actor.organizationId(), actor.consultorioId(),
					persona, candidatas.stream().map(ClaseView::id).toList());
			for (ClaseView clase : candidatas) {
				resultados.stream().filter(r -> r.getClaseId().equals(clase.id())).findFirst().ifPresent(r -> {
					Map<String, Object> fila = fila(clase, null, ctx.zona());
					fila.put("resultado", r.getResultado() == null ? "SIN TOMAR" : r.getResultado().name());
					filas.add(fila);
				});
			}
		}
		else if (persona == null && detalle && candidatas.size() <= MAX_CLASES) {
			for (ClaseView clase : candidatas) {
				DetalleOperativoView datos = asistencias.detalleOperativo(operador, actor.consultorioId(),
						clase.id(), 0, MAX_PARTICIPANTES);
				if (datos.contenido().isEmpty()) filas.add(fila(clase, null, ctx.zona()));
				datos.contenido().forEach(p -> filas.add(fila(clase, p, ctx.zona())));
				if (datos.totalElements() > datos.contenido().size())
					advertencias.add("La clase " + clase.id() + " tiene " + datos.totalElements() + " participantes; se consultaron " + datos.contenido().size() + ".");
			}
		}
		else if (persona == null) {
			candidatas.forEach(c -> filas.add(fila(c, null, ctx.zona())));
			if (detalle && candidatas.size() > MAX_CLASES)
				advertencias.add("Hay " + candidatas.size() + " clases; no incluyo detalle: máximo " + MAX_CLASES + " clases.");
		}
		if (filas.isEmpty() && actividadNombrada(actividad, ctx.pregunta()))
			// "en pilates faltaron Carla y Roberto": no hay esa clase; los turnos individuales no la reemplazan.
			advertencias.add("No hay clases de " + actividad + " en el período consultado.");
		else if (filas.isEmpty())
			advertencias.add("Ninguna clase grupal coincide. Si la pregunta es por turnos o atenciones individuales, consultá turnos o atenciones.");
		if (filas.size() > TOPE) {
			advertencias.add("Hay " + filas.size() + " resultados; muestro los primeros " + TOPE + ".");
			filas.subList(TOPE, filas.size()).clear();
		}
		return new ResultadoDeHerramienta(filas, advertencias, ENLACE, false);
	}

	private static Map<String, Object> fila(ClaseView clase, ParticipanteOperativoView participante, java.time.ZoneId zona) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("clase_id", clase.id());
		fila.put("clase", nombre(clase));
		fila.put("actividad", clase.ofertaNombre());
		fila.put("hora", clase.inicio().atZone(zona).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
		fila.put("inicio", Periodo.horaLocal(clase.inicio(), zona));
		fila.put("dia", Periodo.dia(clase.inicio().atZone(zona).toLocalDate()));
		fila.put("estado_clase", clase.estado());
		if (participante != null) {
			fila.put("persona", participante.apellido() + ", " + participante.nombre());
			fila.put("resultado", participante.asistencia() == null ? null : participante.asistencia().resultado());
		}
		return fila;
	}

	/**
	 * Las clases cuyo titulo contiene {@code texto}, ya empezadas primero y de la mas reciente a la mas
	 * vieja. Si {@code pregunta} nombra un titulo completo MAS LARGO que {@code texto} (el modelo lo
	 * acorto: "yoga para embarazadas" a "yoga"), gana el mas largo; si nombra exactamente "yoga",
	 * vienen todas las de yoga.
	 */
	static List<ClaseView> elegir(List<ClaseView> enElPeriodo, String texto, String pregunta, Instant ahora) {
		if (texto == null || texto.isBlank()) {
			return List.of();
		}
		String buscado = normal(texto);
		String enLaPregunta = normal(pregunta == null ? "" : pregunta);
		record Candidata(ClaseView clase, String titulo) {
		}
		List<Candidata> coinciden = enElPeriodo.stream()
				.filter(c -> nombre(c) != null)
				.map(c -> new Candidata(c, normal(nombre(c))))
				.filter(c -> c.titulo().contains(buscado))
				.toList();
		int masLargo = coinciden.stream()
				.map(Candidata::titulo)
				.filter(enLaPregunta::contains)
				.mapToInt(String::length)
				.max()
				.orElse(-1);
		return coinciden.stream()
				.filter(c -> masLargo <= buscado.length()
						|| (c.titulo().length() == masLargo && enLaPregunta.contains(c.titulo())))
				.map(Candidata::clase)
				.sorted(Comparator.comparing((ClaseView c) -> c.inicio().isAfter(ahora))
						.thenComparing(ClaseView::inicio, Comparator.reverseOrder()))
				.toList();
	}

	/** Su titulo, o el de la oferta si no tiene uno propio (el titulo es opcional al programar). */
	static String nombre(ClaseView clase) {
		return clase.titulo() != null && !clase.titulo().isBlank() ? clase.titulo() : clase.ofertaNombre();
	}

	/** Plegado de la plataforma (sin acentos, minusculas) con los espacios colapsados. */
	static String normal(String texto) {
		return ESPACIOS.matcher(TextoDeBusqueda.plegar(texto)).replaceAll(" ").strip();
	}

	private static final java.util.regex.Pattern NO_ES_ACTIVIDAD = java.util.regex.Pattern.compile(
			"^(hoy|ayer|manana|semana|esta_semana|este_mes|mes|sede.*|norte|centro|\\d.*)$");

	/**
	 * La actividad la nombró el usuario ("en pilates"): aparece en la pregunta, no es un período ni una sede, y no está
	 * escrita como nombre propio ("¿asistió hoy Pérez?" con actividad=Pérez es un mal uso del modelo).
	 */
	static boolean actividadNombrada(String actividad, String pregunta) {
		if (actividad == null || pregunta == null) return false;
		String a = com.akine.platform.spi.listado.TextoDeBusqueda.plegar(actividad).strip();
		if (a.isEmpty() || NO_ES_ACTIVIDAD.matcher(a).matches()) return false;
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!\\p{L})" + java.util.regex.Pattern.quote(a) + "(?!\\p{L})")
				.matcher(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(pregunta));
		if (!m.find()) return false;
		return !Character.isUpperCase(pregunta.codePointAt(Math.min(m.start(), pregunta.length() - 1)))
				|| m.start() == 0 || pregunta.substring(0, m.start()).strip().matches(".*[¿?.!]$");
	}
}
