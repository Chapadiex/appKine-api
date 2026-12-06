package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.person.spi.PacienteDirectory;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.scheduling.application.FiltroDeTurnos;
import com.akine.scheduling.application.OperatingActor;
import com.akine.scheduling.application.RecepcionService;
import com.akine.scheduling.application.TurnoDeCalendarioView;
import com.akine.scheduling.application.TurnoDelDiaView;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Herramientas de turnos del agente. Leen con {@link RecepcionService#delRango}, que exige
 * {@code turno:read} y aplica el alcance del actor. El estado de cada fila es el estado operativo.
 */
abstract class TurnosParaElAgente implements HerramientaDelAgente {

	static final int TOPE = 50;
	static final List<String> ESTADOS = List.of("RESERVADO", "CONFIRMADO", "PRESENTE", "EN_ATENCION", "ATENDIDO",
			"AUSENTE", "RETIRADO", "CANCELADO");
	/** {@code vinieron}: quien llego, este o no atendido todavia. */
	static final Set<String> VINIERON = Set.of("PRESENTE", "EN_ATENCION", "ATENDIDO");
	static final String NO_ENCONTRADA = "No encontré esa persona";
	static final String ENLACE = "/agenda/recepcion";

	private final RecepcionService recepcion;
	private final PacienteDirectory pacientes;
	private final PermissionEvaluator evaluador;

	TurnosParaElAgente(RecepcionService recepcion, PacienteDirectory pacientes, PermissionEvaluator evaluador) {
		this.recepcion = recepcion;
		this.pacientes = pacientes;
		this.evaluador = evaluador;
	}

	ResultadoDeHerramienta leer(ActorDelAsistente actor, Periodo periodo, Long personaId,
			Set<String> estados, String orden, Instant ahora, ZoneId zona, boolean resumen) {
		return leer(actor, periodo, personaId, estados, orden, ahora, zona, resumen, false, null, null, null);
	}

	ResultadoDeHerramienta leer(ActorDelAsistente actor, Periodo periodo, Long personaId,
			Set<String> estados, String orden, Instant ahora, ZoneId zona, boolean resumen, boolean noVinieron, Long profesionalId, Long ofertaId,
			String profesionalNombre) {
		if (actor.organizationId() == null || actor.consultorioId() == null || !evaluador.evaluate(
				new PermissionQuery(actor.accountId(), "turno:read", actor.organizationId(),
						actor.consultorioId(), null, ahora)).granted()) return ResultadoDeHerramienta.denegado();
		if (personaId != null && pacientes.find(actor.organizationId(), personaId).isEmpty()) {
			return new ResultadoDeHerramienta(List.of(), List.of(NO_ENCONTRADA), ENLACE, false);
		}
		OperatingActor operador = new OperatingActor(actor.accountId(), actor.platformAdmin(),
				actor.organizationId(), actor.consultorioId(), actor.roleCode());
		FiltroDeTurnos filtro = FiltroDeTurnos.de(estados, personaId);
		List<TurnoDeCalendarioView> turnos = consultar(operador, actor, periodo, filtro, profesionalId, ofertaId);
		if (noVinieron) turnos = turnos.stream().filter(t -> noLlego(t.turno(), ahora)).toList();
		if (profesionalNombre != null) turnos = turnos.stream().filter(t -> esDe(t.profesionalNombre(), profesionalNombre)).toList();
		if (orden != null) {
			turnos = turnos.stream().filter(t -> "proximo".equals(orden)
					? !t.turno().inicio().isBefore(ahora) : t.turno().inicio().isBefore(ahora)).toList();
		}
		Comparator<TurnoDeCalendarioView> comparador = Comparator.comparing(t -> t.turno().inicio());
		if ("ultimo".equals(orden)) {
			comparador = comparador.reversed();
		}
		turnos = turnos.stream().sorted(comparador).toList();
		List<String> advertencias = new ArrayList<>();
		advertencias.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		if (!noVinieron && estados.equals(Set.of("AUSENTE"))) {
			// "Faltó" también es una reserva pasada sin llegada registrada: se avisa que hay, sin sumarlas al filtro pedido.
			long sinLlegada = consultar(operador, actor, periodo, FiltroDeTurnos.de(Set.of("RESERVADO", "CONFIRMADO"), personaId),
					profesionalId, ofertaId).stream().filter(t -> noLlego(t.turno(), ahora)).count();
			if (sinLlegada > 0) {
				advertencias.add("Además hay " + sinLlegada + " turnos ya pasados, reservados o confirmados, sin llegada registrada.");
				advertencias.add("Para incluirlos, consultá turnos con vinieron=false.");
			}
		}
		if (turnos.isEmpty() && !estados.isEmpty() && !noVinieron) {
			List<TurnoDeCalendarioView> otros = consultar(operador, actor, periodo, FiltroDeTurnos.de(Set.of(), personaId), profesionalId, ofertaId)
					.stream()
					.filter(t -> orden == null || ("proximo".equals(orden)
							? !t.turno().inicio().isBefore(ahora) : t.turno().inicio().isBefore(ahora)))
					.sorted(comparador).toList();
			if (!otros.isEmpty() && personaId != null) {
				// "¿Vino X?" con un filtro de llegada: si X tiene turno en otro estado (ausente, cancelado,
				// reservado), ese estado es la respuesta. Se devuelven esos turnos, avisando que no coinciden.
				advertencias.add("Ningún turno de la persona con estado " + String.join(", ", estados)
						+ " en el período; estos son sus turnos, con el estado que tienen.");
				turnos = otros;
			}
			else if (!otros.isEmpty()) {
				advertencias.add("0 con estado " + String.join(", ", estados)
						+ "; hay " + otros.size() + " turnos en otros estados para el mismo período.");
			}
		}
		if (resumen) {
			int total = turnos.size();
			List<TurnoDeCalendarioView> seleccion = new ArrayList<>();
			turnos.stream().filter(t -> !t.turno().inicio().isBefore(ahora)).limit(5).forEach(seleccion::add);
			turnos.stream().filter(t -> t.turno().inicio().isBefore(ahora))
					.sorted(comparador.reversed()).limit(3).forEach(seleccion::add);
			if (total > seleccion.size()) {
				advertencias.add("Tiene " + total + " turnos en el período; muestro hasta los próximos 5 y los últimos 3.");
			}
			turnos = seleccion;
		}
		int limite = orden == null ? TOPE : 1;
		if (orden == null && turnos.size() > TOPE) {
			advertencias.add("Hay " + turnos.size() + " resultados; muestro los primeros " + TOPE);
		}
		List<Map<String, Object>> filas = turnos.stream().limit(limite).map(t -> fila(t, zona)).toList();
		if (noVinieron) {
			// El estado solo no alcanza: una reserva pasada sin llegada también es "no vino", aunque diga RESERVADO.
			filas = filas.stream().map(f -> {
				Map<String, Object> conAsistencia = new LinkedHashMap<>(f);
				conAsistencia.put("asistencia", "AUSENTE".equals(f.get("estado")) ? "no vino: ausente" : "no vino: sin llegada registrada");
				return (Map<String, Object>) conAsistencia;
			}).toList();
			if (filas.stream().anyMatch(f -> !"AUSENTE".equals(f.get("estado"))))
				advertencias.add("Todas estas filas son turnos sin llegada: también cuentan como que no vinieron los reservados o confirmados ya pasados.");
		}
		return new ResultadoDeHerramienta(filas, advertencias, ENLACE, false);
	}

	static boolean noLlego(TurnoDelDiaView turno, Instant ahora) {
		String estado = turno.operativo() == null ? turno.estado() : turno.operativo().estadoOperativo();
		return "AUSENTE".equals(estado) || (Set.of("RESERVADO", "CONFIRMADO").contains(estado)
				&& turno.llegadaEn() == null && turno.inicio().isBefore(ahora));
	}

	private List<TurnoDeCalendarioView> consultar(OperatingActor operador, ActorDelAsistente actor,
			Periodo periodo, FiltroDeTurnos filtro, Long profesionalId, Long ofertaId) {
		List<TurnoDeCalendarioView> turnos = new ArrayList<>();
		for (LocalDate desde = periodo.desde(); desde.isBefore(periodo.hastaExclusivo()); ) {
			LocalDate hasta = desde.plusDays(42);
			if (hasta.isAfter(periodo.hastaExclusivo())) {
				hasta = periodo.hastaExclusivo();
			}
			turnos.addAll(recepcion.delRango(operador, actor.consultorioId(), desde, hasta,
					profesionalId, ofertaId, true, filtro).turnos());
			desde = hasta;
		}
		return turnos;
	}

	/** Cada palabra del nombre pedido está en el del profesional, sin tildes ni mayúsculas. */
	static boolean esDe(String profesional, String pedido) {
		if (profesional == null) return false;
		String nombre = com.akine.platform.spi.listado.TextoDeBusqueda.plegar(profesional);
		return java.util.Arrays.stream(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(pedido).split("\\s+"))
				.filter(w -> !w.isBlank()).allMatch(nombre::contains);
	}

	static Map<String, Object> fila(TurnoDeCalendarioView calendario, ZoneId zona) {
		TurnoDelDiaView turno = calendario.turno();
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("turno_id", turno.id());
		fila.put("persona_id", turno.personaId());
		fila.put("paciente", turno.personaNombre());
		fila.put("inicio", Periodo.horaLocal(turno.inicio(), zona));
		fila.put("hora", turno.inicio().atZone(zona).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
		fila.put("dia", Periodo.dia(turno.inicio().atZone(zona).toLocalDate()));
		fila.put("estado", turno.operativo() == null ? turno.estado() : turno.operativo().estadoOperativo());
		fila.put("servicio", turno.ofertaNombre());
		fila.put("profesional", calendario.profesionalNombre());
		fila.put("sesion_id", turno.operativo() == null ? null : turno.operativo().sesionId());
		return fila;
	}

	static String fecha(String descripcion) {
		return "{\"type\":\"string\",\"description\":\"" + descripcion
				+ " (YYYY-MM-DD o hoy, ayer, esta_semana, semana_pasada, este_mes, mes_pasado)\"}";
	}

	@Component
	static class Turnos extends TurnosParaElAgente {

		/** "Mis pacientes", "mis turnos", "algún paciente mío": habla de la agenda propia. */
		static final java.util.regex.Pattern PROPIOS = java.util.regex.Pattern.compile("\\b(mio|mios|mia|mias|mis|mi agenda)\\b");
		static final String SOLO_LOS_TUYOS = "Se muestran solo los turnos de tu agenda.";

		private final com.akine.organization.spi.ConsultorioMembershipDirectory memberships;

		Turnos(RecepcionService recepcion, PacienteDirectory pacientes, PermissionEvaluator evaluador) {
			this(recepcion, pacientes, evaluador, null);
		}

		@org.springframework.beans.factory.annotation.Autowired
		Turnos(RecepcionService recepcion, PacienteDirectory pacientes, PermissionEvaluator evaluador,
				com.akine.organization.spi.ConsultorioMembershipDirectory memberships) {
			super(recepcion, pacientes, evaluador);
			this.memberships = memberships;
		}

		/**
		 * Decisión del usuario (06/12): los pacientes "míos" de un profesional son los de su agenda en la sede activa.
		 * No depende de que el modelo pase el filtro: si pregunta un profesional por lo suyo y no filtró, se filtra.
		 */
		private Long agendaPropia(ActorDelAsistente actor, ContextoDeConsulta ctx) {
			if (memberships == null || actor.organizationId() == null || actor.consultorioId() == null
					|| !"PROFESIONAL".equals(actor.roleCode()) || ctx.pregunta() == null
					|| !PROPIOS.matcher(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(ctx.pregunta())).find()) return null;
			return memberships.findByAccount(actor.organizationId(), actor.accountId()).stream()
					.filter(m -> actor.consultorioId().equals(m.consultorioId()) && "PROFESIONAL".equals(m.roleCode()) && m.active())
					.map(com.akine.organization.spi.ConsultorioMembershipSnapshot::membershipId).findFirst().orElse(null);
		}

		private static Map<String, Object> conProfesional(Map<String, Object> entrada, long membershipId) {
			Map<String, Object> copia = new java.util.LinkedHashMap<>(entrada);
			copia.put("profesional_id", membershipId);
			return copia;
		}

		private static ResultadoDeHerramienta conAviso(ResultadoDeHerramienta r) {
			if (r.sinPermiso()) return r;
			List<String> avisos = new java.util.ArrayList<>(r.advertencias());
			avisos.add(SOLO_LOS_TUYOS);
			return new ResultadoDeHerramienta(r.filas(), avisos, r.enlace(), false);
		}

		@Override
		public String nombre() {
			return "turnos";
		}

		@Override
		public String descripcion() {
			return "Lista turnos de la sede; filtra por persona, profesional, oferta o estado. Sin fechas: hoy, o con persona_id "
					+ "desde hace 90 días hasta dentro de 60 días. Sin fechas orden=proximo o ultimo usa ese "
					+ "rango y devuelve uno. Para la hora del turno usá el campo hora. "
					+ "vinieron=true incluye PRESENTE, EN_ATENCION y ATENDIDO; false incluye AUSENTE y reservas o confirmaciones pasadas sin llegada registrada.";
		}

		@Override
		public String esquemaEntrada() {
			return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
					+ "\"orden\":{\"type\":\"string\",\"enum\":[\"proximo\",\"ultimo\"],\"description\":\"Turno más cercano futuro o pasado\"},"
					+ "\"persona_id\":{\"type\":\"integer\",\"description\":\"Solo los turnos de esta persona\"},"
					+ "\"profesional_id\":{\"type\":\"integer\",\"description\":\"ID de la membresía del profesional obtenido de otra herramienta\"},"
					+ "\"profesional\":{\"type\":\"string\",\"description\":\"Nombre del profesional, si no tenés su id (p. ej. Diego Paz)\"},"
					+ "\"oferta_id\":{\"type\":\"integer\",\"description\":\"ID de la oferta obtenido de otra herramienta\"},"
					+ "\"desde\":" + fecha("Primer dia del periodo") + ","
					+ "\"hasta\":" + fecha("Ultimo dia del periodo, inclusive") + ","
					+ "\"estado\":{\"type\":\"string\",\"enum\":[\"RESERVADO\",\"CONFIRMADO\",\"PRESENTE\","
					+ "\"EN_ATENCION\",\"ATENDIDO\",\"AUSENTE\",\"RETIRADO\",\"CANCELADO\"],"
					+ "\"description\":\"Filtra por estado operativo\"},"
					+ "\"vinieron\":{\"type\":\"boolean\",\"description\":\"true: solo los que llegaron "
					+ "(PRESENTE, EN_ATENCION o ATENDIDO); no se combina con estado\"}}}";
		}

		@Override
		public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
				ContextoDeConsulta ctx) {
			Long personaId = EntradaDeHerramienta.id(entrada, "persona_id");
			Long profesionalId = EntradaDeHerramienta.id(entrada, "profesional_id");
			Long ofertaId = EntradaDeHerramienta.id(entrada, "oferta_id");
			String profesionalNombre = EntradaDeHerramienta.texto(entrada, "profesional");
			if (profesionalId == null && profesionalNombre == null && personaId == null) {
				Long propia = agendaPropia(actor, ctx);
				if (propia != null) return conAviso(ejecutar(actor, conProfesional(entrada, propia), ctx));
			}
			String orden = EntradaDeHerramienta.texto(entrada, "orden");
			if (orden != null && !Set.of("proximo", "ultimo").contains(orden)) {
				throw new IllegalArgumentException("orden debe ser proximo o ultimo");
			}
			Periodo defecto = personaId != null || orden != null
					? new Periodo(ctx.hoy().minusDays(90), ctx.hoy().plusDays(60)) : Periodo.delDia(ctx.hoy());
			Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, defecto);
			String estado = EntradaDeHerramienta.texto(entrada, "estado");
			if (estado != null) {
				estado = estado.toUpperCase(Locale.ROOT);
				if (!ESTADOS.contains(estado)) {
					throw new IllegalArgumentException("Estado no valido: '" + estado + "'. Usá uno de "
							+ String.join(", ", ESTADOS));
				}
			}
			boolean resumen = personaId != null && orden == null && entrada.get("desde") == null && entrada.get("hasta") == null;
			if (Boolean.FALSE.equals(entrada.get("vinieron"))) {
				if (estado != null && !estado.equals("AUSENTE")) throw new IllegalArgumentException("Usá vinieron o estado, no los dos");
				return leer(actor, periodo, personaId, Set.of("AUSENTE", "RESERVADO", "CONFIRMADO"), orden, Instant.now(), ctx.zona(), resumen, true, profesionalId, ofertaId, profesionalNombre);
			}
			if (Boolean.TRUE.equals(entrada.get("vinieron"))) {
				if (estado != null) {
					throw new IllegalArgumentException("Usá vinieron o estado, no los dos");
				}
				return leer(actor, periodo, personaId, VINIERON, orden, Instant.now(), ctx.zona(), resumen, false, profesionalId, ofertaId, profesionalNombre);
			}
			return leer(actor, periodo, personaId, estado == null ? Set.of() : Set.of(estado), orden, Instant.now(), ctx.zona(), resumen, false, profesionalId, ofertaId, profesionalNombre);
		}
	}

	@Component
	static class Ausentes extends TurnosParaElAgente {

		Ausentes(RecepcionService recepcion, PacienteDirectory pacientes, PermissionEvaluator evaluador) {
			super(recepcion, pacientes, evaluador);
		}

		@Override
		public String nombre() {
			return "ausentes";
		}

		@Override
		public String descripcion() {
			return "Lista SOLO quienes faltaron (turnos AUSENTE) de la sede activa en una fecha (por defecto hoy). "
					+ "No incluye cancelados ni retirados. No sirve para saber quiénes vinieron o fueron "
					+ "atendidos: para eso usá turnos con vinieron=true. Para la hora del turno usá el campo hora.";
		}

		@Override
		public String esquemaEntrada() {
			return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
					+ "\"fecha\":" + fecha("Dia a consultar") + "}}";
		}

		@Override
		public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
				ContextoDeConsulta ctx) {
			Periodo periodo = Periodo.resolver(entrada.get("fecha"), null, ctx, Periodo.delDia(ctx.hoy()));
			return leer(actor, periodo, null, Set.of("AUSENTE"), null, Instant.now(), ctx.zona(), false);
		}
	}
}
