package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.encounter.application.OperatingActor;
import com.akine.encounter.application.TratamientoService;
import com.akine.encounter.domain.port.TratamientoRepositoryPorts.TratamientoAplicadoEnSede;
import com.akine.person.spi.PacienteDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.identity.spi.AccountDirectory;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.CatalogoSnapshot;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * {@code practicas_aplicadas}: a quien se le aplico una practica, o que practicas se le aplicaron a
 * una persona, en sesiones cerradas de la sede activa.
 *
 * <p>Lee con {@link TratamientoService#aplicados}, que exige {@code hc:read} y recorta a la
 * actividad propia si el permiso viene limitado: es el caso que el SQL libre no puede resolver
 * (diseño §10.8), porque las vistas no saben de relacion asistencial.
 *
 * <p>Lo planificado no es lo realizado (RN-M14-004): esto lee tratamientos realmente registrados en
 * una atencion cerrada, no el Plan de Tratamiento ni los turnos.
 */
@Component
class PracticasAplicadasEnElAsistente implements HerramientaDelAgente {

	static final String SOLO_PROPIOS = "Sólo tus pacientes: tu permiso para ver historias clínicas está "
			+ "limitado a tu propia actividad.";
	static final String SIN_PERSONA = "No encontré esa persona";

	private final TratamientoService tratamientos;
	private final CatalogoDirectory catalogo;
	private final PacienteDirectory personas;
	private final PermissionEvaluator evaluador;
	private final ConsultorioMembershipDirectory memberships;
	private final AccountDirectory cuentas;

	PracticasAplicadasEnElAsistente(TratamientoService tratamientos, CatalogoDirectory catalogo,
			PacienteDirectory personas, PermissionEvaluator evaluador, ConsultorioMembershipDirectory memberships, AccountDirectory cuentas) {
		this.tratamientos = tratamientos;
		this.catalogo = catalogo;
		this.personas = personas;
		this.evaluador = evaluador;
		this.memberships = memberships;
		this.cuentas = cuentas;
	}

	@Override
	public String nombre() {
		return "practicas_aplicadas";
	}

	@Override
	public String descripcion() {
		return "A quién se le aplicó o quiénes recibieron una práctica (p. ej. TENS, magneto, ultrasonido), "
				+ "o qué prácticas o tratamientos recibió una persona, en un período (por defecto los últimos 30 días); "
				+ "sirve aunque la pregunta sólo nombre la práctica y el período. Son los tratamientos "
				+ "aplicados en sesiones cerradas de la sede. No responde turnos, deudas, planes de tratamiento "
				+ "ni sesiones abiertas. Necesita 'practica' o 'persona_id' (o las dos).";
	}

	@Override
	public String esquemaEntrada() {
		return """
				{"type":"object","additionalProperties":false,"properties":{
				"practica":{"type":"string","description":"Nombre o código de la práctica, sin importar tildes ni mayúsculas (p. ej. TENS)"},
				"persona_id":{"type":"integer","description":"Id de la persona, de buscar_persona"},
				"desde":{"type":"string","description":"YYYY-MM-DD o hoy, ayer, esta_semana, semana_pasada, este_mes, mes_pasado"},
				"hasta":{"type":"string","description":"YYYY-MM-DD o hoy, ayer, esta_semana, semana_pasada, este_mes, mes_pasado"}}}""";
	}

	@Override
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
			ContextoDeConsulta ctx) {

		if (actor.organizationId() == null || actor.consultorioId() == null || !concedido(actor, "hc:read"))
			return ResultadoDeHerramienta.denegado();
		String practica = EntradaDeHerramienta.texto(entrada, "practica");
		Long personaId = EntradaDeHerramienta.id(entrada, "persona_id");
		if (practica == null && personaId == null) {
			throw new IllegalArgumentException("Indicá 'practica' o 'persona_id' (o las dos)");
		}
		Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx,
				Periodo.ultimosDias(ctx.hoy(), 30));

		List<String> advertencias = new ArrayList<>();
		boolean porDefecto = entrada.get("desde") == null && entrada.get("hasta") == null;
		advertencias.add("Período consultado: " + (porDefecto ? "últimos 30 días, " : "") + "del " + periodo.desde()
				+ " al " + periodo.hasta() + ".");
		if (personaId != null && personas.find(actor.organizationId(), personaId).isEmpty()) {
			return new ResultadoDeHerramienta(List.of(), List.of(SIN_PERSONA), null, false);
		}

		List<Long> practicaIds = List.of();
		if (practica != null) {
			List<CatalogoSnapshot> candidatas = resolverPractica(actor.organizationId(), practica, periodo, ctx);
			if (candidatas.isEmpty()) {
				return new ResultadoDeHerramienta(List.of(),
						List.of("No encontré la práctica '" + practica + "'"), null, false);
			}
			if (candidatas.stream().noneMatch(c -> TextoDeBusqueda.algunoContiene(practica, c.codigo(), c.name()))) {
				advertencias.add("No hay una práctica llamada '" + practica + "': se buscó la parecida "
						+ candidatas.stream().map(CatalogoSnapshot::name).collect(Collectors.joining(", ")) + ".");
			}
			if (candidatas.size() > 1) {
				advertencias.add("'" + practica + "' coincide con varias prácticas; incluyo todas: "
						+ candidatas.stream().map(c -> c.name() + " (" + c.codigo() + ")")
								.collect(Collectors.joining(", ")));
			}
			practicaIds = candidatas.stream().map(CatalogoSnapshot::id).toList();
		}

		OperatingActor operador = new OperatingActor(actor.accountId(), actor.platformAdmin(),
				actor.organizationId(), actor.consultorioId());
		TratamientoService.Aplicados aplicados = tratamientos.aplicados(operador, actor.consultorioId(),
				periodo.desde(), periodo.hastaExclusivo(), ctx.zona(), practicaIds, personaId);

		if (aplicados.soloPropios()) {
			advertencias.add(SOLO_PROPIOS);
		}
		if (aplicados.total() > aplicados.filas().size()) {
			advertencias.add("Hay " + aplicados.total() + " resultados; muestro los primeros "
					+ aplicados.filas().size());
		}
		List<Map<String, Object>> filas = aplicados.filas().stream()
				.map(t -> fila(t, actor.organizationId())).toList();
		return new ResultadoDeHerramienta(filas, advertencias, null, false);
	}

	/**
	 * Primero las coincidencias exactas de codigo o nombre; si no hay, las que lo contienen. Siempre
	 * sin tildes ni mayusculas.
	 */
	private List<CatalogoSnapshot> resolverPractica(Long organizationId, String texto, Periodo periodo, ContextoDeConsulta ctx) {
		String buscado = TextoDeBusqueda.plegar(texto.strip());
		List<CatalogoSnapshot> vigentes = catalogo.practicasEnPeriodo(organizationId, periodo.desdeInstante(ctx.zona()), periodo.hastaInstante(ctx.zona()));
		List<CatalogoSnapshot> exactas = vigentes.stream()
				.filter(c -> buscado.equals(TextoDeBusqueda.plegar(c.codigo()))
						|| buscado.equals(TextoDeBusqueda.plegar(c.name())))
				.toList();
		if (!exactas.isEmpty()) {
			return exactas;
		}
		List<CatalogoSnapshot> contienen = vigentes.stream()
				.filter(c -> TextoDeBusqueda.algunoContiene(texto, c.codigo(), c.name()))
				.toList();
		if (!contienen.isEmpty()) return contienen;
		// "magnetoterapia" por "Magneto": cada palabra significativa de lo pedido empieza con una del nombre
		// (o al revés). Las genéricas ("terapia", "sesión") no cuentan.
		List<String> pedidas = palabras(buscado);
		if (pedidas.isEmpty()) return List.of();
		return vigentes.stream()
				.filter(c -> {
					List<String> nombre = palabras(TextoDeBusqueda.plegar(c.name()));
					return pedidas.stream().allMatch(w -> nombre.stream().anyMatch(n -> w.startsWith(n) || n.startsWith(w)));
				})
				.toList();
	}

	private static final java.util.Set<String> GENERICAS = java.util.Set.of("terapia", "terapias", "rehabilitacion",
			"evaluacion", "kinesiologia", "sesion", "sesiones", "practica", "practicas", "tratamiento", "tratamientos");

	private static List<String> palabras(String plegado) {
		return java.util.Arrays.stream(plegado.split("[^\\p{L}\\p{N}]+"))
				.filter(w -> w.length() >= 5 && !GENERICAS.contains(w)).toList();
	}

	private Map<String, Object> fila(TratamientoAplicadoEnSede t, long organizationId) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("fecha", t.fecha().toString());
		fila.put("dia", Periodo.dia(t.fecha()));
		fila.put("persona_id", t.personaId());
		fila.put("persona", t.personaNombre());
		fila.put("practica_id", t.practicaId());
		fila.put("practica", t.practicaNombre());
		fila.put("zona", t.zona());
		fila.put("lateralidad", t.lateralidad());
		fila.put("sesion_id", t.sesionId());
		fila.put("profesional_membership_id", t.profesionalMembershipId());
		memberships.find(organizationId, t.profesionalMembershipId()).flatMap(m -> cuentas.cuenta(m.accountId()))
				.ifPresent(c -> fila.put("profesional", c.nombreCompleto()));
		fila.values().removeIf(Objects::isNull);
		return fila;
	}
	private boolean concedido(ActorDelAsistente actor, String permiso) {
		return evaluador.evaluate(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(),
				actor.consultorioId(), null, java.time.Instant.now())).granted();
	}

}
