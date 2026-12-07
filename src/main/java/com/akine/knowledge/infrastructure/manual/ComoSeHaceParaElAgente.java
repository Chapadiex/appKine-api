package com.akine.knowledge.infrastructure.manual;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.knowledge.application.manual.IndiceDelManual;
import com.akine.knowledge.application.manual.PasajeEncontrado;
import com.akine.knowledge.application.manual.VisibilidadDelManual;
import com.akine.knowledge.domain.manual.FichaDelManual;
import com.akine.knowledge.domain.manual.TipoDePasaje;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * {@code como_se_hace}: pasajes textuales del manual de usuario, filtrados por lo que la persona puede ver
 * y priorizando la pantalla actual. Devuelve los mejores candidatos y el agente elige y cita; no hace una
 * segunda llamada al modelo.
 */
@Component
class ComoSeHaceParaElAgente implements HerramientaDelAgente {

	/**
	 * Pasajes que ve el modelo, con hasta {@link #POR_FICHA} de la misma ficha. Medido sobre la búsqueda desplegada
	 * (palabras + vectores) con 55 preguntas de tarea conocida: la correcta llega en 25 con 3 pasajes, 28 con 4 y
	 * tope por ficha (la conciliación entre ellas: sus 3 primeros eran de Financiadores) y 30 con 5; cada pasaje de
	 * más se procesa en cada pregunta de uso, y 5 llevaron una a 11.700 tokens y al plazo.
	 */
	static final int PASAJES = 4;
	static final int POR_FICHA = 2;
	/** Candidatos que se buscan en el indice antes de recortar a {@link #PASAJES}. */
	static final int CANDIDATOS = 8;
	private static final Pattern PIDE_DEFINICION =
			Pattern.compile("\\bque (es|son|significa|significan|quiere decir)\\b|\\bdiferencia entre\\b");

	private final IndiceDelManual indice;
	private final VisibilidadDelManual visibilidad;

	ComoSeHaceParaElAgente(IndiceDelManual indice, VisibilidadDelManual visibilidad) {
		this.indice = indice;
		this.visibilidad = visibilidad;
	}

	@Override
	public String nombre() {
		return "como_se_hace";
	}

	@Override
	public String descripcion() {
		return "Busca en el manual de usuario de AKINE como se hace una tarea o que significa un termino, y devuelve "
				+ "los pasajes textuales con su pantalla. Citalos tal cual; si ninguno responde, decilo. "
				+ "No sirve para montos (cuánto o cómo se cobra, lo que paga un afiliado, coseguro): usá arancel_vigente.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"pregunta\":{\"type\":\"string\",\"description\":\"La pregunta de uso, con las palabras de la "
				+ "persona\"}},\"required\":[\"pregunta\"]}";
	}

	@Override
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
			ContextoDeConsulta ctx) {
		String pregunta = EntradaDeHerramienta.texto(entrada, "pregunta");
		if (pregunta == null) {
			throw new IllegalArgumentException("Falta 'pregunta'");
		}
		if (actor.organizationId() == null || actor.consultorioId() == null) {
			return ResultadoDeHerramienta.denegado();
		}
		Predicate<FichaDelManual> visible = visibilidad.para(actor.accountId(), actor.organizationId(),
				actor.consultorioId());
		List<Map<String, Object>> filas = variados(candidatos(pregunta, visible, ctx.rutaActual())).stream()
				.map(ComoSeHaceParaElAgente::fila).toList();
		List<String> avisos = new java.util.ArrayList<>();
		if (filas.isEmpty()) avisos.add("El manual no tiene un pasaje sobre eso");
		// El manual explica cómo se usa AKINE, no los montos de la sede: si la pregunta los pide, es otra herramienta.
		String normalizada = normalizar(pregunta);
		if (PIDE_MONTOS.matcher(normalizada).find() && !PIDE_DEFINICION.matcher(normalizada).find()
				&& !PROCEDIMIENTO.matcher(normalizada).find())
			avisos.add(com.akine.assistant.spi.ResultadoDeHerramienta.REDIRIGE + "arancel_vigente. El manual no tiene los montos de la sede.");
		return new ResultadoDeHerramienta(filas, avisos, null, false);
	}

	/**
	 * Los pasajes candidatos. Las definiciones del glosario compiten solo si la pregunta pide una
	 * definicion ("¿qué es...?", "¿qué significa...?"): ante "¿cómo cierro la atención?" el glosario de
	 * "sesión o atención" le ganaba a la tarea.
	 */
	List<PasajeEncontrado> candidatos(String pregunta, Predicate<FichaDelManual> visible, String rutaActual) {
		boolean pideDefinicion = PIDE_DEFINICION.matcher(normalizar(pregunta)).find();
		return indice.buscar(pregunta, visible, rutaActual, CANDIDATOS * 2).stream()
				.filter(p -> pideDefinicion || p.pasaje().tipo() != TipoDePasaje.TERMINO)
				.limit(CANDIDATOS)
				.toList();
	}

	private static final java.util.regex.Pattern PIDE_MONTOS = java.util.regex.Pattern.compile(
			"\\b(cobra|cobran|cobrar|cobro|precio|precios|arancel|aranceles|coseguro|cuesta|cuestan|vale|valor|paga|pagan|monto|cubre|cobertura)\\b");

	/** "¿Cómo se cobra un turno?", "¿dónde cargo el arancel?": uso del sistema, aunque nombre montos. */
	private static final java.util.regex.Pattern PROCEDIMIENTO = java.util.regex.Pattern.compile(
			"\\b(como|donde) (se |lo |la |los |las )?(cobra|cobro|carga|cargo|cargan|configura|configuro|registra|registro|edita|edito|modifica|modifico|anula|anulo|abre|abro|cierra|cierro|hace|hago|usa|uso)\\b"
					+ "|\\b(cargar|configurar|registrar|editar|modificar|anular|pantalla)\\b");

	private static String normalizar(String texto) {
		return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
				.toLowerCase(Locale.ROOT);
	}

	/**
	 * Los {@link #PASAJES} primeros con hasta {@link #POR_FICHA} de la misma ficha; si no alcanzan, se completan con
	 * los que se saltearon, en su orden. Así una ficha muy parecida no tapa a otra, y una pregunta que es toda de una
	 * ficha sigue viendo sus pasajes.
	 */
	static List<PasajeEncontrado> variados(List<PasajeEncontrado> candidatos) {
		List<PasajeEncontrado> elegidos = new java.util.ArrayList<>();
		List<PasajeEncontrado> salteados = new java.util.ArrayList<>();
		Map<String, Integer> porFicha = new java.util.HashMap<>();
		for (PasajeEncontrado p : candidatos) {
			if (elegidos.size() < PASAJES && porFicha.merge(p.ficha().id(), 1, Integer::sum) <= POR_FICHA) elegidos.add(p);
			else salteados.add(p);
		}
		salteados.stream().limit(PASAJES - elegidos.size()).forEach(elegidos::add);
		elegidos.sort(java.util.Comparator.comparingInt(candidatos::indexOf));
		return elegidos;
	}

	/** Una línea que es solo una captura: el modelo no la ve y el pasaje citado no la necesita. */
	private static final java.util.regex.Pattern CAPTURA = java.util.regex.Pattern.compile("(?m)^!\\[[^\\]]*]\\([^)]*\\)\\s*$\\n?");

	static Map<String, Object> fila(PasajeEncontrado p) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("ficha", p.ficha().id());
		fila.put("titulo", p.ficha().titulo() + " → " + p.pasaje().titulo());
		fila.put("texto", CAPTURA.matcher(p.pasaje().markdown()).replaceAll("").strip());
		fila.put("ruta", p.ficha().rutas().stream().filter(r -> !r.contains(":")).findFirst().orElse(null));
		return fila;
	}
}
