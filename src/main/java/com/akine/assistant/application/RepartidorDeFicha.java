package com.akine.assistant.application;

import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.platform.spi.modelo.FuncionDeIa;
import com.akine.platform.spi.modelo.MensajeChat;
import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.ModelosPorCentro;
import com.akine.platform.spi.modelo.OpcionesGeneracion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reparte un texto dictado entre los campos de la ficha de ingreso con el servicio de IA del plan del
 * centro. Como {@link RepartidorDeEvaluacion}, pero cada dato vuelve con la cita del dictado de donde
 * sale, y {@link ControlDeLaFicha} descarta lo que la cita no respalda.
 *
 * <p>El modelo solo propone. Un JSON roto o con otra forma, o un item con un campo fuera de la lista o
 * un texto que no es texto, se descarta: el dictado entero (o lo que ese item decia) vuelve por
 * cobertura como observacion {@code SIN_UBICAR}, asi que nada se pierde.
 *
 * <p>No registra el texto ni la respuesta del modelo.
 */
public class RepartidorDeFicha {

	private static final Logger log = LoggerFactory.getLogger(RepartidorDeFicha.class);

	/**
	 * Tope de salida. Cuenta los tokens de pensamiento adaptativo ademas del JSON, y cada item lleva su
	 * cita: la evaluacion usa 1500 y aca no entra. Se ajusta con lo medido en F2 contra el modelo real
	 * (el caso mas largo, con {@code effort=low}).
	 */
	static final int MAX_TOKENS = 4000;
	/** Repartir no es crear: la temperatura 0 no se manda a Claude, que la rechaza. */
	private static final OpcionesGeneracion OPCIONES = new OpcionesGeneracion(BigDecimal.ZERO, MAX_TOKENS, true);
	static final int MAX_VALOR = 500;
	static final int MAX_ZONA = 120;
	static final int MAX_CITA = 1000;

	/**
	 * Esquema de la salida estructurada: {@code campo}, el {@code tipo} del antecedente y el valor de la
	 * {@code ACTIVIDAD} son enumeraciones, asi que el modelo no puede salirse de ellas. Cuatro formas de item:
	 * la de la actividad (valor del catalogo), la del antecedente (con tipo, anio y zona), la del detalle de
	 * la actividad (con {@code vecesPorSemana}, que valida {@link ControlDeLaFicha}) y la del resto,
	 * donde una {@code CONDICION} negada ("no es hipertenso") lleva {@code "negado": true}. Lo opcional se
	 * omite en vez de ir en null. El adaptador completa el {@code additionalProperties}.
	 */
	static final String ESQUEMA = """
			{"type":"object","properties":{"items":{"type":"array","items":{"anyOf":[\
			{"type":"object","properties":{"campo":{"type":"string","enum":["ACTIVIDAD"]},\
			"valor":{"type":"string","enum":["SEDENTARIO","OCASIONAL","REGULAR","DEPORTISTA"]},\
			"cita":{"type":"string"}},"required":["campo","valor","cita"]},\
			{"type":"object","properties":{"campo":{"type":"string","enum":["ANTECEDENTE"]},\
			"tipo":{"type":"string","enum":["MEDICO","QUIRURGICO","ALERGIA","MEDICACION","FAMILIAR","HABITO","OTRO"]},\
			"valor":{"type":"string"},"anio":{"type":"integer"},"zona":{"type":"string"},\
			"cita":{"type":"string"}},"required":["campo","tipo","valor","cita"]},\
			{"type":"object","properties":{"campo":{"type":"string","enum":["DETALLE_ACTIVIDAD"]},\
			"valor":{"type":"string"},"vecesPorSemana":{"type":"integer"},"cita":{"type":"string"}},\
			"required":["campo","valor","cita"]},\
			{"type":"object","properties":{"campo":{"type":"string","enum":["OCUPACION","PESO","ALTURA",\
			"CONDICION","OTRA_CONDICION","OBSERVACION"]},\
			"valor":{"type":"string"},"negado":{"type":"boolean"},"cita":{"type":"string"}},\
			"required":["campo","valor","cita"]}\
			]}}},"required":["items"]}""";

	private final ModelosPorCentro modelos;
	private final String prompt;
	private final Duration plazo;
	private final JsonMapper json = JsonMapper.builder().build();

	/**
	 * @param modelos el modelo de cada centro segun su plan; sin IA o sin credencial, la propuesta responde 503
	 */
	public RepartidorDeFicha(ModelosPorCentro modelos, String prompt, Duration plazo) {
		this.modelos = modelos;
		this.prompt = prompt;
		this.plazo = plazo;
	}

	public PropuestaDeFicha repartir(Long organizationId, String texto) {
		String crudo;
		try {
			crudo = modelos.para(organizationId, FuncionDeIa.DICTADO).completarJson(List.of(
					new MensajeChat(MensajeChat.Rol.SISTEMA, prompt),
					new MensajeChat(MensajeChat.Rol.USUARIO, texto)), ESQUEMA, OPCIONES, plazo);
		}
		catch (ModeloNoDisponibleException e) {
			throw new DictadoNoDisponibleException(e);
		}
		return leer(crudo, texto);
	}

	PropuestaDeFicha leer(String crudo, String dictado) {
		return ControlDeLaFicha.controlar(dictado, interpretar(crudo));
	}

	private List<ItemDeFicha> interpretar(String crudo) {
		JsonNode raiz;
		try {
			raiz = json.readTree(crudo == null ? "" : crudo);
		}
		catch (JacksonException e) {
			log.warn("El modelo devolvio una propuesta de ficha ilegible");
			return List.of();
		}
		JsonNode items = raiz == null || !raiz.isObject() ? null : raiz.get("items");
		if (items == null || !items.isArray()) {
			return List.of();
		}
		List<ItemDeFicha> leidos = new ArrayList<>();
		for (JsonNode nodo : items) {
			ItemDeFicha item = item(nodo);
			if (item != null) {
				leidos.add(item);
			}
		}
		return leidos;
	}

	/** El item, o {@code null} si no tiene la forma: campo de la lista, y valor y cita de texto. */
	private static ItemDeFicha item(JsonNode nodo) {
		if (!nodo.isObject()) {
			return null;
		}
		String campo = texto(nodo.get("campo"), 40);
		String valor = texto(nodo.get("valor"), MAX_VALOR);
		String cita = texto(nodo.get("cita"), MAX_CITA);
		if (campo == null || valor == null || cita == null) {
			return null;
		}
		CampoDeFicha campoDeFicha;
		try {
			campoDeFicha = CampoDeFicha.valueOf(campo.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			return null;
		}
		// Una condicion negada llega como NEGADO: el control comprueba la negacion en la cita.
		JsonNode negado = nodo.get("negado");
		OrigenDeItemDeFicha origen = campoDeFicha == CampoDeFicha.CONDICION && negado != null && negado.isBoolean()
				&& negado.asBoolean() ? OrigenDeItemDeFicha.NEGADO : OrigenDeItemDeFicha.MODELO;
		Integer vecesPorSemana = campoDeFicha == CampoDeFicha.DETALLE_ACTIVIDAD ? entero(nodo.get("vecesPorSemana")) : null;
		return new ItemDeFicha(campoDeFicha, texto(nodo.get("tipo"), 40), valor, entero(nodo.get("anio")),
				texto(nodo.get("zona"), MAX_ZONA), cita, origen, vecesPorSemana);
	}

	/** El texto sin espacios de los bordes; {@code null} si no es texto, esta vacio o pasa de {@code maximo}. */
	private static String texto(JsonNode nodo, int maximo) {
		if (nodo == null || !nodo.isString()) {
			return null;
		}
		String valor = nodo.asString().strip();
		return valor.isEmpty() || valor.length() > maximo ? null : valor;
	}

	/** Un entero, como numero o como texto: los modelos chicos no siempre respetan el tipo. */
	private static Integer entero(JsonNode nodo) {
		if (nodo == null) {
			return null;
		}
		if (nodo.isIntegralNumber()) {
			return nodo.canConvertToInt() ? nodo.asInt() : null;
		}
		if (nodo.isString()) {
			try {
				return Integer.valueOf(nodo.asString().strip());
			}
			catch (NumberFormatException e) {
				return null;
			}
		}
		return null;
	}
}
