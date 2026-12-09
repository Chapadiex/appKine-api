package com.akine.assistant.application;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.akine.assistant.application.CampoDeFicha.*;
import static com.akine.assistant.application.OrigenDeItemDeFicha.MODELO;
import static com.akine.assistant.application.OrigenDeItemDeFicha.NEGADO;
import static com.akine.assistant.application.OrigenDeItemDeFicha.SIN_UBICAR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Una prueba por regla del control, cada una con su caso en contra. */
class ControlDeLaFichaTest {

	private static final int ANIO = 2026;

	private static ItemDeFicha item(CampoDeFicha campo, String valor, String cita) {
		return new ItemDeFicha(campo, null, valor, null, null, cita, MODELO);
	}

	private static ItemDeFicha antecedente(String tipo, String valor, String cita) {
		return new ItemDeFicha(ANTECEDENTE, tipo, valor, null, null, cita, MODELO);
	}

	private static List<ItemDeFicha> controlar(String dictado, ItemDeFicha... items) {
		return ControlDeLaFicha.controlar(dictado, List.of(items), ANIO).items();
	}

	private static List<String> campos(List<ItemDeFicha> items) {
		return items.stream().map(i -> i.campo() + ":" + i.valor() + ":" + i.origen()).toList();
	}

	// ------------------------------------------------------------------ cita textual

	@Test
	void una_cita_inventada_se_descarta_y_el_dictado_vuelve_por_cobertura() {
		List<ItemDeFicha> items = controlar("Tiene diabetes.", item(CONDICION, "HIPERTENSION", "tiene hipertensión"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Tiene diabetes:SIN_UBICAR");
	}

	@Test
	void la_cita_vale_sin_importar_tildes_mayusculas_puntuacion_ni_numeros_en_letras() {
		List<ItemDeFicha> items = controlar("Pesa SETENTA y dos kilos, es Alérgico.",
				item(PESO, "72", "pesa 72 kilos"),
				antecedente("ALERGIA", "alergico", "es alergico"));

		assertThat(campos(items)).containsExactly("PESO:72:MODELO", "ANTECEDENTE:alergico:MODELO");
	}

	@Test
	void una_cita_vacia_o_con_palabras_de_mas_se_descarta() {
		List<ItemDeFicha> items = controlar("Toma enalapril.",
				antecedente("MEDICACION", "enalapril", ""),
				antecedente("MEDICACION", "enalapril", "toma enalapril todos los dias"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Toma enalapril:SIN_UBICAR");
	}

	@Test
	void la_cita_es_de_palabras_enteras() {
		List<ItemDeFicha> items = controlar("Es docente.", item(OCUPACION, "docente", "docen"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Es docente:SIN_UBICAR");
	}

	// ------------------------------------------------------------------ valor dentro de la cita

	@Test
	void un_texto_que_la_cita_no_dice_se_descarta() {
		List<ItemDeFicha> items = controlar("Toma enalapril.", antecedente("MEDICACION", "aspirina", "toma enalapril"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Toma enalapril:SIN_UBICAR");
	}

	@Test
	void un_peso_que_la_cita_no_dice_se_descarta() {
		assertThat(campos(controlar("Pesa 80 kilos.", item(PESO, "82", "pesa 80 kilos"))))
				.containsExactly("OBSERVACION:Pesa 80 kilos:SIN_UBICAR");
		assertThat(campos(controlar("Pesa setenta y dos kilos con cinco.", item(PESO, "72.5", "pesa 72 kilos"))))
				.containsExactly("OBSERVACION:Pesa setenta y dos kilos con cinco:SIN_UBICAR");
	}

	@Test
	void el_peso_acepta_cifras_letras_y_un_decimal() {
		assertThat(campos(controlar("Pesa setenta y dos kilos.", item(PESO, "72", "Pesa setenta y dos kilos"))))
				.containsExactly("PESO:72:MODELO");
		assertThat(campos(controlar("Pesa 72,5 kilos.", item(PESO, "72.5", "pesa 72,5 kilos"))))
				.containsExactly("PESO:72.5:MODELO");
		assertThat(campos(controlar("Pesa 100 kilos.", item(PESO, "100 kg", "pesa 100 kilos"))))
				.containsExactly("PESO:100:MODELO");
	}

	@Test
	void la_altura_en_metros_o_en_centimetros_es_la_misma() {
		for (String dicho : List.of("mide 1,84", "mide 1.84", "mide un metro ochenta y cuatro", "mide uno ochenta y cuatro",
				"mide 1 metro 84", "mide 184", "mide ciento ochenta y cuatro")) {
			assertThat(campos(controlar(dicho + ".", item(ALTURA, "184", dicho)))).as(dicho)
					.containsExactly("ALTURA:184:MODELO");
		}
		assertThat(campos(controlar("Estatura uno ochenta y cuatro.", item(ALTURA, "184", "uno ochenta y cuatro"))))
				.as("sin contexto en la cita").contains("ALTURA:184:MODELO");
	}

	@Test
	void una_altura_que_la_cita_no_dice_se_descarta() {
		List<ItemDeFicha> items = controlar("Mide 174.", item(ALTURA, "184", "mide 174"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Mide 174:SIN_UBICAR");
	}

	@Test
	void el_anio_y_la_zona_que_la_cita_no_dice_se_quitan_y_el_antecedente_queda() {
		ItemDeFicha propuesto = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de rodilla", 2018, "hombro",
				"se operó la rodilla en 2019", MODELO);

		List<ItemDeFicha> items = controlar("Se operó la rodilla en 2019.", propuesto);

		assertThat(items).singleElement().satisfies(i -> {
			assertThat(i.anio()).isNull();
			assertThat(i.zona()).isNull();
			assertThat(i.valor()).isEqualTo("operación de rodilla");
		});
	}

	@Test
	void el_anio_y_la_zona_que_la_cita_dice_se_conservan() {
		ItemDeFicha propuesto = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de rodilla", 2019, "rodilla",
				"se operó la rodilla en 2019", MODELO);

		List<ItemDeFicha> items = controlar("Se operó la rodilla en 2019.", propuesto);

		assertThat(items).singleElement().satisfies(i -> {
			assertThat(i.anio()).isEqualTo(2019);
			assertThat(i.zona()).isEqualTo("rodilla");
			assertThat(i.tipo()).isEqualTo("QUIRURGICO");
		});
	}

	// ------------------------------------------------------------------ rangos

	@Test
	void peso_y_altura_fuera_de_rango_se_descartan() {
		assertThat(campos(controlar("Pesa 500 kilos.", item(PESO, "500", "pesa 500 kilos")))).doesNotContain("PESO:500:MODELO");
		assertThat(campos(controlar("Pesa 0,5 kilos.", item(PESO, "0.5", "pesa 0,5 kilos")))).doesNotContain("PESO:0.5:MODELO");
		assertThat(campos(controlar("Pesa 82,55 kilos.", item(PESO, "82.55", "pesa 82,55 kilos"))))
				.doesNotContain("PESO:82.55:MODELO");
		assertThat(campos(controlar("Mide 20 centímetros.", item(ALTURA, "20", "mide 20 centímetros"))))
				.doesNotContain("ALTURA:20:MODELO");
		assertThat(campos(controlar("Mide 300.", item(ALTURA, "300", "mide 300")))).doesNotContain("ALTURA:300:MODELO");
	}

	@Test
	void los_extremos_del_rango_se_aceptan() {
		assertThat(campos(controlar("Pesa 400 kilos.", item(PESO, "400", "pesa 400 kilos")))).contains("PESO:400:MODELO");
		assertThat(campos(controlar("Pesa 1 kilo.", item(PESO, "1", "pesa 1 kilo")))).contains("PESO:1:MODELO");
		assertThat(campos(controlar("Mide 250.", item(ALTURA, "250", "mide 250")))).contains("ALTURA:250:MODELO");
		assertThat(campos(controlar("Mide 30.", item(ALTURA, "30", "mide 30")))).contains("ALTURA:30:MODELO");
	}

	@Test
	void el_anio_fuera_de_1900_y_el_actual_se_quita() {
		ItemDeFicha viejo = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de rodilla", 1850, null,
				"operación de rodilla en 1850", MODELO);
		ItemDeFicha futuro = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de cadera", 2027, null,
				"operación de cadera en 2027", MODELO);

		List<ItemDeFicha> items = controlar("Operación de rodilla en 1850. Operación de cadera en 2027.", viejo, futuro);

		assertThat(items).hasSize(2).allSatisfy(i -> assertThat(i.anio()).isNull());
	}

	// ------------------------------------------------------------------ catalogos

	@Test
	void una_condicion_del_catalogo_se_carga_con_su_codigo() {
		assertThat(campos(controlar("Tiene diabetes.", item(CONDICION, "diabetes", "tiene diabetes"))))
				.containsExactly("CONDICION:DIABETES:MODELO");
		assertThat(campos(controlar("Tiene artrosis.", item(CONDICION, "artrosis", "tiene artrosis"))))
				.containsExactly("CONDICION:Artrosis:MODELO");
		assertThat(campos(controlar("Tiene celiaquía.", item(CONDICION, "Celiaquia", "tiene celiaquía"))))
				.containsExactly("CONDICION:Celiaquía:MODELO");
	}

	@Test
	void una_condicion_fuera_de_la_lista_pasa_a_otra_condicion_con_el_texto_de_la_cita() {
		List<ItemDeFicha> items = controlar("Tiene lupus eritematoso.", item(CONDICION, "LUPUS", "tiene lupus eritematoso"));

		assertThat(items).singleElement().satisfies(i -> {
			assertThat(i.campo()).isEqualTo(OTRA_CONDICION);
			assertThat(i.valor()).isEqualTo("tiene lupus eritematoso");
			assertThat(i.cita()).isEqualTo("tiene lupus eritematoso");
			assertThat(i.origen()).isEqualTo(MODELO);
		});
	}

	@Test
	void una_condicion_negada_fuera_de_la_lista_tambien_va_como_negada() {
		List<ItemDeFicha> items = controlar("No tiene lupus.", item(CONDICION, "LUPUS", "no tiene lupus"));

		assertThat(campos(items)).containsExactly("OBSERVACION:no tiene lupus:NEGADO");
	}

	@Test
	void un_nivel_de_actividad_fuera_del_catalogo_se_descarta() {
		List<ItemDeFicha> items = controlar("Es atleta.", item(ACTIVIDAD, "ATLETA", "es atleta"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Es atleta:SIN_UBICAR");
	}

	@Test
	void un_tipo_de_antecedente_fuera_del_catalogo_se_descarta() {
		List<ItemDeFicha> items = controlar("Toma enalapril.", antecedente("PASTILLA", "enalapril", "toma enalapril"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Toma enalapril:SIN_UBICAR");
	}

	// ------------------------------------------------------------------ negacion

	@Test
	void un_negador_antes_del_valor_manda_el_item_a_observaciones_como_negado() {
		assertThat(campos(controlar("No es sedentario.", item(ACTIVIDAD, "SEDENTARIO", "no es sedentario"))))
				.containsExactly("OBSERVACION:no es sedentario:NEGADO");
		assertThat(campos(controlar("Sin alergias conocidas.", antecedente("ALERGIA", "alergias conocidas", "sin alergias conocidas"))))
				.containsExactly("OBSERVACION:sin alergias conocidas:NEGADO");
		assertThat(campos(controlar("Nunca fumó.", antecedente("HABITO", "fumó", "nunca fumó"))))
				.containsExactly("OBSERVACION:nunca fumó:NEGADO");
		assertThat(campos(controlar("Niega alergias.", antecedente("ALERGIA", "alergias", "niega alergias"))))
				.containsExactly("OBSERVACION:niega alergias:NEGADO");
		assertThat(campos(controlar("No es alérgico a nada.", antecedente("ALERGIA", "alérgico", "no es alérgico a nada"))))
				.containsExactly("OBSERVACION:no es alérgico a nada:NEGADO");
	}

	@Test
	void un_negador_despues_del_valor_no_niega() {
		List<ItemDeFicha> items = controlar("Tiene diabetes, no insulinodependiente.",
				item(CONDICION, "DIABETES", "tiene diabetes, no insulinodependiente"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO");
	}

	@Test
	void una_correccion_con_no_y_coma_se_carga() {
		List<ItemDeFicha> items = controlar("Pesa 80, no, el peso son 82.", item(PESO, "82", "no, el peso son 82"));

		assertThat(campos(items)).containsExactly("PESO:82:MODELO", "OBSERVACION:Pesa 80:SIN_UBICAR");
	}

	@Test
	void el_negador_de_otra_frase_de_la_cita_no_niega() {
		List<ItemDeFicha> items = controlar("No fuma. Toma enalapril.",
				antecedente("MEDICACION", "enalapril", "no fuma. toma enalapril"));

		assertThat(campos(items)).containsExactly("ANTECEDENTE:enalapril:MODELO");
	}

	@Test
	void nada_de_actividad_es_sedentarismo_y_no_una_negacion() {
		assertThat(campos(controlar("Nada de actividad.", item(ACTIVIDAD, "SEDENTARIO", "nada de actividad"))))
				.containsExactly("ACTIVIDAD:SEDENTARIO:MODELO");
		assertThat(campos(controlar("No hace actividad.", item(ACTIVIDAD, "SEDENTARIO", "no hace actividad"))))
				.containsExactly("ACTIVIDAD:SEDENTARIO:MODELO");
	}

	@Test
	void lo_negado_se_dice_una_vez_y_cubre_su_frase() {
		List<ItemDeFicha> items = controlar("Sin alergias conocidas.",
				antecedente("ALERGIA", "alergias", "sin alergias conocidas"),
				antecedente("ALERGIA", "conocidas", "sin alergias conocidas"));

		assertThat(campos(items)).containsExactly("OBSERVACION:sin alergias conocidas:NEGADO");
	}

	@Test
	void una_observacion_del_modelo_con_negador_no_es_un_dato_negado() {
		List<ItemDeFicha> items = controlar("Sin dolor al caminar.", item(OBSERVACION, "sin dolor al caminar", "sin dolor al caminar"));

		assertThat(campos(items)).containsExactly("OBSERVACION:sin dolor al caminar:MODELO");
	}

	// ------------------------------------------------------------------ duplicados

	@Test
	void la_misma_descripcion_en_el_mismo_campo_y_tipo_es_un_solo_item() {
		List<ItemDeFicha> items = controlar("Alérgico a la penicilina. Penicilina.",
				antecedente("ALERGIA", "penicilina", "alérgico a la penicilina"),
				antecedente("ALERGIA", "Penicilina", "penicilina"));

		assertThat(campos(items)).containsExactly("ANTECEDENTE:penicilina:MODELO");
	}

	@Test
	void la_misma_descripcion_con_otro_tipo_no_es_un_duplicado() {
		List<ItemDeFicha> items = controlar("Alergia a la aspirina. Toma aspirina.",
				antecedente("ALERGIA", "aspirina", "alergia a la aspirina"),
				antecedente("MEDICACION", "aspirina", "toma aspirina"));

		assertThat(campos(items)).containsExactly("ANTECEDENTE:aspirina:MODELO", "ANTECEDENTE:aspirina:MODELO");
	}

	@Test
	void en_un_campo_de_un_solo_valor_queda_la_correccion() {
		List<ItemDeFicha> items = controlar("Pesa 80, no, el peso son 82.",
				item(PESO, "80", "pesa 80"), item(PESO, "82", "el peso son 82"));

		assertThat(campos(items)).containsExactly("PESO:82:MODELO");
	}

	// ------------------------------------------------------------------ una cita, un dato

	@Test
	void dos_campos_con_la_misma_cita_dejan_el_de_mayor_prioridad_y_el_otro_no_se_pierde() {
		String dictado = "Tiene diabetes, sedentario.";

		List<ItemDeFicha> items = controlar(dictado,
				item(CONDICION, "DIABETES", "Tiene diabetes, sedentario"),
				item(ACTIVIDAD, "SEDENTARIO", "Tiene diabetes, sedentario"));

		assertThat(campos(items)).containsExactly("ACTIVIDAD:SEDENTARIO:MODELO",
				"OBSERVACION:Tiene diabetes, sedentario:SIN_UBICAR");
	}

	@Test
	void la_prioridad_es_peso_altura_actividad_ocupacion_antecedente_condicion_otra_condicion_observacion() {
		List<CampoDeFicha> orden = List.of(PESO, ALTURA, ACTIVIDAD, OCUPACION, ANTECEDENTE, CONDICION, OTRA_CONDICION,
				OBSERVACION);
		String dictado = "Pesa 82 mide 184 sedentario docente penicilina diabetes lupus nota";
		for (int i = 0; i + 1 < orden.size(); i++) {
			CampoDeFicha mayor = orden.get(i);
			CampoDeFicha menor = orden.get(i + 1);
			ItemDeFicha a = itemParaPrioridad(mayor, dictado);
			ItemDeFicha b = itemParaPrioridad(menor, dictado);
			// Gana el de mayor prioridad sin importar el orden en que lo propuso el modelo.
			for (List<ItemDeFicha> propuestos : List.of(List.of(a, b), List.of(b, a))) {
				List<ItemDeFicha> delModelo = ControlDeLaFicha.controlar(dictado, propuestos, ANIO).items().stream()
						.filter(x -> x.origen() == MODELO).toList();
				assertThat(delModelo).as(mayor + " > " + menor).extracting(ItemDeFicha::campo).containsExactly(mayor);
			}
		}
	}

	private static ItemDeFicha itemParaPrioridad(CampoDeFicha campo, String cita) {
		return switch (campo) {
			case PESO -> item(PESO, "82", cita);
			case ALTURA -> item(ALTURA, "184", cita);
			case ACTIVIDAD -> item(ACTIVIDAD, "SEDENTARIO", cita);
			case OCUPACION -> item(OCUPACION, "docente", cita);
			case ANTECEDENTE -> antecedente("ALERGIA", "penicilina", cita);
			case CONDICION -> item(CONDICION, "DIABETES", cita);
			case OTRA_CONDICION -> item(OTRA_CONDICION, "lupus", cita);
			default -> item(OBSERVACION, "nota", cita);
		};
	}

	@Test
	void una_observacion_que_comparte_cita_con_un_dato_se_descarta_sin_repetirse() {
		List<ItemDeFicha> items = controlar("Pesa 82 kilos.",
				item(OBSERVACION, "pesa 82 kilos", "pesa 82 kilos"), item(PESO, "82", "pesa 82 kilos"));

		assertThat(campos(items)).containsExactly("PESO:82:MODELO");
	}

	@Test
	void la_actividad_y_su_detalle_pueden_compartir_cita() {
		List<ItemDeFicha> items = controlar("Juega al fútbol dos veces por semana.",
				item(ACTIVIDAD, "REGULAR", "juega al fútbol dos veces por semana"),
				item(DETALLE_ACTIVIDAD, "juega al fútbol", "juega al fútbol dos veces por semana"));

		assertThat(campos(items)).containsExactly("ACTIVIDAD:REGULAR:MODELO", "DETALLE_ACTIVIDAD:juega al fútbol:MODELO");
	}

	@Test
	void dos_items_del_mismo_campo_pueden_compartir_cita() {
		List<ItemDeFicha> items = controlar("Tiene diabetes e hipertensión.",
				item(CONDICION, "DIABETES", "tiene diabetes e hipertensión"),
				item(CONDICION, "HIPERTENSION", "tiene diabetes e hipertensión"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO", "CONDICION:HIPERTENSION:MODELO");
	}

	@Test
	void citas_que_no_se_pisan_no_chocan() {
		List<ItemDeFicha> items = controlar("Tiene diabetes, sedentario.",
				item(CONDICION, "DIABETES", "tiene diabetes"), item(ACTIVIDAD, "SEDENTARIO", "sedentario"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO", "ACTIVIDAD:SEDENTARIO:MODELO");
	}

	@Test
	void el_detalle_de_la_actividad_pasa_de_120_caracteres_y_se_descarta() {
		String largo = "juega " + "al futbol con sus amigos ".repeat(6);

		List<ItemDeFicha> items = controlar(largo + ".", item(DETALLE_ACTIVIDAD, largo.strip(), largo.strip()));

		assertThat(items).noneMatch(i -> i.campo() == DETALLE_ACTIVIDAD);
	}

	// ------------------------------------------------------------------ cobertura

	@Test
	void una_frase_que_ninguna_cita_cubre_vuelve_tal_cual_como_sin_ubicar() {
		String dictado = "Pesa 82 kilos. Le duele la rodilla izquierda cuando camina.";

		List<ItemDeFicha> items = controlar(dictado, item(PESO, "82", "pesa 82 kilos"));

		assertThat(items).hasSize(2);
		assertThat(items.get(1)).isEqualTo(ItemDeFicha.observacion("Le duele la rodilla izquierda cuando camina", SIN_UBICAR));
	}

	@Test
	void lo_que_las_citas_cubren_no_se_repite() {
		String dictado = "Es docente. Pesa 82 kilos. Alérgico a la penicilina.";

		List<ItemDeFicha> items = controlar(dictado,
				item(OCUPACION, "docente", "es docente"),
				item(PESO, "82", "pesa 82 kilos"),
				antecedente("ALERGIA", "penicilina", "alérgico a la penicilina"));

		assertThat(items).extracting(ItemDeFicha::origen).containsOnly(MODELO);
	}

	@Test
	void sin_items_todo_el_dictado_vuelve_por_cobertura() {
		List<ItemDeFicha> items = controlar("Tiene diabetes. Toma enalapril.");

		assertThat(campos(items)).containsExactly("OBSERVACION:Tiene diabetes:SIN_UBICAR",
				"OBSERVACION:Toma enalapril:SIN_UBICAR");
	}

	@Test
	void primero_van_los_del_modelo_despues_lo_negado_y_al_final_lo_sin_ubicar() {
		String dictado = "Sin alergias conocidas. Tiene diabetes. Le duele la espalda.";

		List<ItemDeFicha> items = controlar(dictado,
				antecedente("ALERGIA", "alergias", "sin alergias conocidas"),
				item(CONDICION, "DIABETES", "tiene diabetes"));

		assertThat(items).extracting(ItemDeFicha::origen, ItemDeFicha::valor).containsExactly(
				tuple(MODELO, "DIABETES"),
				tuple(NEGADO, "sin alergias conocidas"),
				tuple(SIN_UBICAR, "Le duele la espalda"));
	}

	@Test
	void un_antecedente_familiar_no_es_una_condicion_del_paciente() {
		List<ItemDeFicha> items = controlar("El padre es diabético.",
				antecedente("FAMILIAR", "padre diabético", "el padre es diabético"));

		assertThat(items).singleElement().satisfies(i -> {
			assertThat(i.campo()).isEqualTo(ANTECEDENTE);
			assertThat(i.tipo()).isEqualTo("FAMILIAR");
		});
	}
}
