package com.akine.knowledge.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.BibliografiaDelAgente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.knowledge.application.BusquedaService;
import com.akine.knowledge.domain.BibliotecaAjustes;
import com.akine.knowledge.domain.PermissionCodes;
import com.akine.knowledge.spi.BibliotecaDirectory;
import com.akine.knowledge.spi.PasajeRecuperado;
import com.akine.organization.spi.FuncionIa;
import com.akine.organization.spi.FuncionesIaDelCentro;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.texto.Extracto;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code buscar_en_bibliografia}: los pasajes de los libros del centro que superan el corte de la busqueda, con
 * su libro y paginas. Devuelve el texto y el agente responde solo con el; no hace una segunda llamada al modelo.
 */
@Component
class BibliografiaParaElAgente implements HerramientaDelAgente {

	/**
	 * Pasajes que se buscan. Un pedazo tiene hasta 1000 caracteres (unos 300 tokens), asi que 5 son como mucho
	 * unos 1.500 tokens en la vuelta que los lee; es la misma cantidad que la respuesta breve de Consultar
	 * bibliografia. Con menos, una pregunta que toca dos libros pierde uno; con mas, se paga texto en cada
	 * pregunta y la respuesta de la burbuja es corta igual. Los que no superan el corte no viajan.
	 */
	static final int PASAJES = 5;

	private final BibliotecaDirectory biblioteca;
	private final BibliotecaAjustes ajustes;
	private final FuncionesIaDelCentro funcionesIa;
	private final PermissionEvaluator permisos;

	BibliografiaParaElAgente(BibliotecaDirectory biblioteca, BibliotecaAjustes ajustes,
			FuncionesIaDelCentro funcionesIa, PermissionEvaluator permisos) {
		this.biblioteca = biblioteca;
		this.ajustes = ajustes;
		this.funcionesIa = funcionesIa;
		this.permisos = permisos;
	}

	@Override
	public String nombre() {
		return BibliografiaDelAgente.NOMBRE;
	}

	@Override
	public String descripcion() {
		return "Busca en los libros que cargo el centro (bibliografia) y devuelve pasajes textuales con libro y "
				+ "paginas. Usala para preguntas sobre lo que dice la bibliografia: cuadros, ejercicios, tratamientos, "
				+ "indicaciones. No trae datos de pacientes ni de la sede, ni explica como se usa AKINE.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"pregunta\":{\"type\":\"string\",\"description\":\"La pregunta con las palabras de la persona, "
				+ "sin nombres ni documentos\"}},\"required\":[\"pregunta\"]}";
	}

	/** Mismas condiciones que Consultar bibliografia: despliegue, funcion del centro y {@code biblioteca:consultar}. */
	@Override
	public boolean disponiblePara(ActorDelAsistente actor) {
		if (!ajustes.habilitada() || actor.organizationId() == null || actor.consultorioId() == null
				|| !funcionesIa.prendida(actor.organizationId(), FuncionIa.BIBLIOTECA)) {
			return false;
		}
		return permisos.evaluate(new PermissionQuery(actor.accountId(), PermissionCodes.BIBLIOTECA_CONSULTAR,
				actor.organizationId(), actor.consultorioId(), null, Instant.now())).granted();
	}

	@Override
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
			ContextoDeConsulta ctx) {
		if (!disponiblePara(actor)) {
			return ResultadoDeHerramienta.denegado();
		}
		String pregunta = EntradaDeHerramienta.texto(entrada, "pregunta");
		if (pregunta == null) {
			throw new IllegalArgumentException("Falta 'pregunta'");
		}
		long orgId = actor.organizationId();
		if (!biblioteca.hayLibrosListos(orgId)) {
			return new ResultadoDeHerramienta(List.of(), List.of(BibliografiaDelAgente.SIN_LIBROS), null, false);
		}
		List<Map<String, Object>> filas = biblioteca
				.buscar(orgId, Extracto.primeros(pregunta, BusquedaService.CONSULTA_MAXIMA), PASAJES)
				.pasajes().stream()
				.filter(PasajeRecuperado::superaCorte)
				.map(BibliografiaParaElAgente::fila)
				.toList();
		return new ResultadoDeHerramienta(filas, List.of(), null, false);
	}

	private static Map<String, Object> fila(PasajeRecuperado p) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put(BibliografiaDelAgente.LIBRO_ID, p.libroId());
		fila.put(BibliografiaDelAgente.TITULO, p.titulo());
		fila.put(BibliografiaDelAgente.PAGINA_DESDE, p.paginaDesde());
		fila.put(BibliografiaDelAgente.PAGINA_HASTA, p.paginaHasta());
		fila.put(BibliografiaDelAgente.TEXTO, p.texto());
		return fila;
	}
}
