package com.akine.assistant.application;

import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.platform.infrastructure.modelo.ModeloDeLenguajeDePrueba;
import com.akine.platform.spi.modelo.MensajeChat;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepartidorDeFichaTest {

	private final RepartidorDeFicha repartidor =
			new RepartidorDeFicha(organizacion -> null, "prompt", Duration.ofSeconds(1));

	@Test
	void carga_lo_que_el_modelo_propone_con_cita() {
		String dictado = "Tiene diabetes, sedentario. Alérgico a la penicilina.";
		String modelo = """
				{"items":[
				 {"campo":"CONDICION","valor":"DIABETES","cita":"Tiene diabetes"},
				 {"campo":"ACTIVIDAD","valor":"SEDENTARIO","cita":"sedentario"},
				 {"campo":"ANTECEDENTE","tipo":"ALERGIA","valor":"penicilina","cita":"Alérgico a la penicilina"}]}""";

		PropuestaDeFicha p = repartidor.leer(modelo, dictado);

		assertThat(p.items()).extracting(ItemDeFicha::campo, ItemDeFicha::valor, ItemDeFicha::origen)
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple(CampoDeFicha.CONDICION, "DIABETES", OrigenDeItemDeFicha.MODELO),
						org.assertj.core.groups.Tuple.tuple(CampoDeFicha.ACTIVIDAD, "SEDENTARIO", OrigenDeItemDeFicha.MODELO),
						org.assertj.core.groups.Tuple.tuple(CampoDeFicha.ANTECEDENTE, "penicilina", OrigenDeItemDeFicha.MODELO));
		assertThat(p.items().get(2).tipo()).isEqualTo("ALERGIA");
	}

	@Test
	void el_detalle_de_la_actividad_trae_las_veces_por_semana_y_el_control_las_valida() {
		String dictado = "Sale a caminar tres veces por semana. Hace natación.";
		String modelo = """
				{"items":[
				 {"campo":"DETALLE_ACTIVIDAD","valor":"sale a caminar","vecesPorSemana":3,
				  "cita":"Sale a caminar tres veces por semana"},
				 {"campo":"OCUPACION","valor":"natación","vecesPorSemana":2,"cita":"Hace natación"}]}""";

		PropuestaDeFicha p = repartidor.leer(modelo, dictado);

		assertThat(p.items()).extracting(ItemDeFicha::campo, ItemDeFicha::valor, ItemDeFicha::vecesPorSemana)
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple(CampoDeFicha.DETALLE_ACTIVIDAD, "Sale a caminar", 3),
						org.assertj.core.groups.Tuple.tuple(CampoDeFicha.OCUPACION, "natación", null));
		assertThat(RepartidorDeFicha.ESQUEMA).contains("\"vecesPorSemana\":{\"type\":\"integer\"}");
	}

	@Test
	void un_json_roto_deja_el_dictado_entero_como_sin_ubicar() {
		PropuestaDeFicha p = repartidor.leer("{\"items\":[{\"campo\":", "Tiene diabetes");

		assertThat(p.items()).containsExactly(
				ItemDeFicha.observacion("Tiene diabetes", OrigenDeItemDeFicha.SIN_UBICAR));
	}

	@Test
	void una_respuesta_nula_o_vacia_tambien_va_por_cobertura() {
		assertThat(repartidor.leer(null, "Toma enalapril").items()).hasSize(1);
		assertThat(repartidor.leer("", "Toma enalapril").items()).hasSize(1);
		assertThat(repartidor.leer("", "Toma enalapril").items().get(0).origen())
				.isEqualTo(OrigenDeItemDeFicha.SIN_UBICAR);
	}

	@Test
	void una_forma_invalida_de_la_raiz_va_por_cobertura() {
		for (String crudo : List.of("[]", "\"hola\"", "{}", "{\"items\":{\"campo\":\"PESO\"}}", "{\"items\":null}",
				"{\"items\":\"nada\"}")) {
			PropuestaDeFicha p = repartidor.leer(crudo, "Toma enalapril");

			assertThat(p.items()).as(crudo)
					.containsExactly(ItemDeFicha.observacion("Toma enalapril", OrigenDeItemDeFicha.SIN_UBICAR));
		}
	}

	@Test
	void las_claves_de_mas_se_ignoran() {
		PropuestaDeFicha p = repartidor.leer("""
				{"items":[{"campo":"CONDICION","valor":"DIABETES","cita":"Tiene diabetes","confianza":0.9,
				           "comentario":"seguro"}],"nota":"x"}""", "Tiene diabetes");

		assertThat(p.items()).hasSize(1);
		assertThat(p.items().get(0).valor()).isEqualTo("DIABETES");
	}

	@Test
	void un_item_con_tipos_mal_se_descarta_y_su_frase_no_se_pierde() {
		String dictado = "Tiene diabetes. Toma enalapril. Pesa 82 kilos.";
		String modelo = """
				{"items":[
				 {"campo":"CONDICION","valor":["DIABETES"],"cita":"Tiene diabetes"},
				 {"campo":"ANTECEDENTE","tipo":"MEDICACION","valor":"enalapril","cita":7},
				 {"campo":"PESO","valor":82,"cita":"Pesa 82 kilos"},
				 {"campo":"INVENTADO","valor":"x","cita":"Tiene diabetes"},
				 {"campo":null,"valor":"x","cita":"Tiene diabetes"},
				 "texto suelto",
				 {"campo":"CONDICION","valor":"  ","cita":"Tiene diabetes"}]}""";

		PropuestaDeFicha p = repartidor.leer(modelo, dictado);

		assertThat(p.items()).extracting(ItemDeFicha::origen).containsOnly(OrigenDeItemDeFicha.SIN_UBICAR);
		assertThat(p.items()).extracting(ItemDeFicha::valor)
				.containsExactly("Tiene diabetes", "Toma enalapril", "Pesa 82 kilos");
	}

	@Test
	void el_anio_como_texto_se_acepta_y_como_basura_se_ignora() {
		PropuestaDeFicha texto = repartidor.leer("""
				{"items":[{"campo":"ANTECEDENTE","tipo":"QUIRURGICO","valor":"operación de rodilla",
				           "anio":"2019","cita":"se operó la rodilla en 2019"}]}""", "Se operó la rodilla en 2019");
		PropuestaDeFicha basura = repartidor.leer("""
				{"items":[{"campo":"ANTECEDENTE","tipo":"QUIRURGICO","valor":"operación de rodilla",
				           "anio":"hace poco","cita":"se operó la rodilla en 2019"}]}""", "Se operó la rodilla en 2019");

		assertThat(texto.items().get(0).anio()).isEqualTo(2019);
		assertThat(basura.items().get(0).anio()).isNull();
	}

	@Test
	void manda_el_prompt_y_el_dictado_con_el_esquema_cerrado_y_4000_tokens() {
		ModeloDeLenguajeDePrueba modelo = new ModeloDeLenguajeDePrueba("{\"items\":[]}");
		List<List<MensajeChat>> vistos = new ArrayList<>();
		modelo.responderCon(mensajes -> {
			vistos.add(mensajes);
			return "{\"items\":[]}";
		});
		RepartidorDeFicha conModelo = new RepartidorDeFicha(organizacion -> modelo, "el prompt", Duration.ofSeconds(1));

		PropuestaDeFicha p = conModelo.repartir(7L, "Tiene diabetes");

		assertThat(vistos).hasSize(1);
		assertThat(vistos.get(0)).extracting(MensajeChat::rol)
				.containsExactly(MensajeChat.Rol.SISTEMA, MensajeChat.Rol.USUARIO);
		assertThat(vistos.get(0).get(0).texto()).isEqualTo("el prompt");
		assertThat(vistos.get(0).get(1).texto()).isEqualTo("Tiene diabetes");
		assertThat(p.items()).hasSize(1);
		assertThat(RepartidorDeFicha.MAX_TOKENS).isEqualTo(4000);
	}

	@Test
	void el_esquema_es_json_y_fija_los_catalogos() throws Exception {
		JsonNode esquema = JsonMapper.builder().build().readTree(RepartidorDeFicha.ESQUEMA);
		String texto = esquema.toString();

		assertThat(esquema.get("required").get(0).asString()).isEqualTo("items");
		for (String campo : java.util.Arrays.stream(CampoDeFicha.values()).map(Enum::name).toList()) {
			assertThat(texto).contains("\"" + campo + "\"");
		}
		for (String tipo : CatalogoDeLaFicha.TIPOS_DE_ANTECEDENTE) {
			assertThat(texto).contains("\"" + tipo + "\"");
		}
		for (String nivel : CatalogoDeLaFicha.ACTIVIDADES) {
			assertThat(texto).contains("\"" + nivel + "\"");
		}
	}

	@Test
	void el_prompt_supera_el_minimo_cacheable_y_no_tiene_nada_variable() throws Exception {
		String prompt = new String(getClass().getResourceAsStream("/asistente/prompt-ficha-dictada.txt").readAllBytes(),
				StandardCharsets.UTF_8);

		assertThat(prompt.length()).isGreaterThan(2200);
		assertThat(prompt).doesNotContainPattern("\\b20[12]\\d-\\d\\d-\\d\\d\\b").doesNotContain("%s", "{{", "${");
	}

	@Test
	void sin_servicio_de_ia_responde_dictado_no_disponible() {
		RepartidorDeFicha sinIa = new RepartidorDeFicha(organizacion -> {
			throw new ModeloSinServicioException(ModeloSinServicioException.Motivo.SIN_IA);
		}, "prompt", Duration.ofSeconds(1));

		assertThatThrownBy(() -> sinIa.repartir(7L, "dolor 5")).isInstanceOf(DictadoNoDisponibleException.class);
	}

	@Test
	void el_prompt_pide_el_nivel_solo_con_palabras_de_nivel_y_las_lesiones_como_medicas() throws Exception {
		String prompt = new String(getClass().getResourceAsStream("/asistente/prompt-ficha-dictada.txt").readAllBytes(),
				StandardCharsets.UTF_8);

		assertThat(prompt).contains("NUNCA deduzcas el nivel de una frecuencia", "nada de actividad",
				"son tipo MEDICO, no OTRO", "no hagas DETALLE_ACTIVIDAD con eso", "\"anio\" siempre con cuatro cifras",
				"Hechos distintos van en items distintos", "la ocupacion actual, corta",
				"solo lleva palabras de su propia cita", "un infarto no es CARDIOPATIA",
				"proponé UN solo DETALLE_ACTIVIDAD con todas");
	}

	@Test
	void una_condicion_con_negado_llega_al_control_como_negada() {
		PropuestaDeFicha p = repartidor.leer("""
				{"items":[{"campo":"CONDICION","valor":"HIPERTENSION","negado":true,"cita":"No es hipertenso"}]}""",
				"No es hipertenso.");

		assertThat(p.items()).singleElement().satisfies(i -> {
			assertThat(i.campo()).isEqualTo(CampoDeFicha.CONDICION);
			assertThat(i.valor()).isEqualTo("HIPERTENSION");
			assertThat(i.origen()).isEqualTo(OrigenDeItemDeFicha.NEGADO);
		});
	}

	@Test
	void el_prompt_pide_las_condiciones_negadas_como_condicion() throws Exception {
		String prompt = new String(getClass().getResourceAsStream("/asistente/prompt-ficha-dictada.txt").readAllBytes(),
				StandardCharsets.UTF_8);

		assertThat(prompt).contains("\"negado\": true", "\"negado\":true", "salvo las condiciones de la lista",
				"no es una negacion");
		assertThat(RepartidorDeFicha.ESQUEMA).contains("\"negado\":{\"type\":\"boolean\"}");
	}
}
