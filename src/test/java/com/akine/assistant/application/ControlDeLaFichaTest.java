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

		// "Pesa 80" lo corrigio el que dicta: no es informacion perdida y no va a observaciones.
		assertThat(campos(items)).containsExactly("PESO:82:MODELO");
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

		// Corregido en el acto ("no, el peso son 82"): se descarta sin observacion.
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

		assertThat(campos(items)).containsExactly("ACTIVIDAD:REGULAR:MODELO", "DETALLE_ACTIVIDAD:Juega al fútbol:MODELO");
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

	// ------------------------------------------------------------------ S1b: correcciones de la corrida 1

	@Test
	void una_condicion_con_codigo_exige_que_la_cita_la_nombre() {
		// n-largo-02: un infarto no es cardiopatia.
		List<ItemDeFicha> items = controlar("Le pusieron dos stents después de un infarto.",
				item(CONDICION, "CARDIOPATIA", "después de un infarto"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Le pusieron dos stents después de un infarto:SIN_UBICAR");
	}

	@Test
	void una_condicion_con_codigo_se_carga_con_cualquiera_de_sus_sinonimos() {
		assertThat(campos(controlar("Tiene presión alta.", item(CONDICION, "HIPERTENSION", "tiene presión alta"))))
				.containsExactly("CONDICION:HIPERTENSION:MODELO");
		assertThat(campos(controlar("Tiene problemas del corazón.", item(CONDICION, "CARDIOPATIA", "tiene problemas del corazón"))))
				.containsExactly("CONDICION:CARDIOPATIA:MODELO");
		assertThat(campos(controlar("Toma sintrom.", item(CONDICION, "ANTICOAGULADO", "toma sintrom"))))
				.containsExactly("CONDICION:ANTICOAGULADO:MODELO");
		assertThat(campos(controlar("Tiene asma.", item(CONDICION, "RESPIRATORIA", "tiene asma"))))
				.containsExactly("CONDICION:RESPIRATORIA:MODELO");
	}

	@Test
	void una_condicion_tipica_tambien_exige_su_raiz_en_la_cita() {
		assertThat(campos(controlar("Le duele la rodilla.", item(CONDICION, "Artrosis", "le duele la rodilla"))))
				.doesNotContain("CONDICION:Artrosis:MODELO");
		assertThat(campos(controlar("Tiene hernia de disco.", item(CONDICION, "Hernia de disco", "tiene hernia de disco"))))
				.containsExactly("CONDICION:Hernia de disco:MODELO");
	}

	@Test
	void todas_las_palabras_con_contenido_del_valor_tienen_que_estar_en_la_frase() {
		// El infarto esta en otra frase: "dos stents despues de un infarto" agrega lo que esta frase no dice.
		List<ItemDeFicha> items = controlar("Le pusieron dos stents hace cuatro años, en 2022. Tuvo un infarto.",
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "dos stents después de un infarto", 2022, null,
						"Le pusieron dos stents hace cuatro años, en 2022", MODELO));

		assertThat(items).noneMatch(i -> i.campo() == ANTECEDENTE);
		assertThat(items).extracting(ItemDeFicha::origen).containsOnly(SIN_UBICAR);
	}

	@Test
	void la_raiz_de_cuatro_letras_deja_pasar_operacion_por_opero() {
		List<ItemDeFicha> items = controlar("Se operó de menisco.", antecedente("QUIRURGICO", "operación de menisco", "se operó de menisco"));

		assertThat(campos(items)).containsExactly("ANTECEDENTE:operación de menisco:MODELO");
	}

	@Test
	void un_valor_con_una_palabra_que_la_frase_no_dice_se_descarta_en_todos_los_campos_de_texto() {
		assertThat(campos(controlar("Se operó de rodilla en 2019.",
				antecedente("QUIRURGICO", "cirugía de hombro", "se operó de rodilla en 2019"))))
				.noneMatch(c -> c.startsWith("ANTECEDENTE"));
		assertThat(campos(controlar("Es jubilado.", item(OCUPACION, "jubilado de la fábrica", "es jubilado"))))
				.noneMatch(c -> c.startsWith("OCUPACION"));
		assertThat(campos(controlar("Camina todos los días.", item(DETALLE_ACTIVIDAD, "camina cuarenta minutos", "camina todos los días"))))
				.noneMatch(c -> c.startsWith("DETALLE"));
		assertThat(campos(controlar("Tiene lupus.", item(OTRA_CONDICION, "lupus eritematoso", "tiene lupus"))))
				.noneMatch(c -> c.startsWith("OTRA"));
		assertThat(campos(controlar("Duerme mal.", item(OBSERVACION, "duerme mal por el estrés", "duerme mal"))))
				.containsExactly("OBSERVACION:Duerme mal:SIN_UBICAR");
	}

	@Test
	void sedentario_no_se_descarta_por_los_negadores_de_nada_de_actividad() {
		for (String dicho : List.of("nada de actividad", "no hace actividad física", "sin actividad", "no hace ninguna actividad",
				"sin actividad física", "no practica deporte", "no hace ejercicio")) {
			assertThat(campos(controlar(dicho + ".", item(ACTIVIDAD, "SEDENTARIO", dicho)))).as(dicho)
					.containsExactly("ACTIVIDAD:SEDENTARIO:MODELO");
		}
		assertThat(campos(controlar("No es sedentario.", item(ACTIVIDAD, "SEDENTARIO", "no es sedentario"))))
				.containsExactly("OBSERVACION:no es sedentario:NEGADO");
	}

	@Test
	void y_medio_suma_medio_kilo_o_medio_metro() {
		// n-pa-02 y n-largo-03
		assertThat(campos(controlar("Pesa setenta y dos kilos y medio.", item(PESO, "72.5", "Pesa setenta y dos kilos y medio"))))
				.containsExactly("PESO:72.5:MODELO");
		assertThat(campos(controlar("Pesa 62 kilos y medio.", item(PESO, "62,5", "pesa 62 kilos y medio"))))
				.containsExactly("PESO:62.5:MODELO");
		assertThat(campos(controlar("Mide un metro y medio.", item(ALTURA, "150", "mide un metro y medio"))))
				.containsExactly("ALTURA:150:MODELO");
		assertThat(campos(controlar("Pesa setenta y dos kilos y medio.", item(PESO, "72", "pesa setenta y dos kilos y medio"))))
				.contains("PESO:72:MODELO");
		assertThat(campos(controlar("Mide un metro y medio.", item(ALTURA, "100", "mide un metro y medio"))))
				.doesNotContain("ALTURA:100:MODELO");
	}

	@Test
	void un_metro_con_cuarenta_y_cinco_es_145() {
		assertThat(campos(controlar("Mide un metro con cuarenta y cinco.", item(ALTURA, "145", "mide un metro con cuarenta y cinco"))))
				.containsExactly("ALTURA:145:MODELO");
	}

	private static ItemDeFicha cirugiaEn(Integer anio, String cita) {
		return new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de vesícula", anio, null, cita, MODELO);
	}

	@Test
	void los_anios_dichos_en_letras_en_dos_cifras_o_partidos_se_aceptan() {
		assertThat(controlar("Se operó de la vesícula en el dos mil quince.", cirugiaEn(2015, "se operó de la vesícula en el dos mil quince")).get(0).anio())
				.as("dos mil quince").isEqualTo(2015);
		assertThat(controlar("Se operó de la vesícula en 20-25.", cirugiaEn(2025, "se operó de la vesícula en 20-25")).get(0).anio())
				.as("20-25").isEqualTo(2025);
		assertThat(controlar("Se operó de la vesícula en el veintitrés.", cirugiaEn(2023, "se operó de la vesícula en el veintitrés")).get(0).anio())
				.as("en el veintitrés").isEqualTo(2023);
		assertThat(controlar("Se operó de la vesícula en el 23.", cirugiaEn(2023, "se operó de la vesícula en el 23")).get(0).anio())
				.as("en el 23").isEqualTo(2023);
		assertThat(controlar("Se operó de la vesícula en mil novecientos ochenta.", cirugiaEn(1980, "se operó de la vesícula en mil novecientos ochenta")).get(0).anio())
				.as("mil novecientos ochenta").isEqualTo(1980);
	}

	@Test
	void el_anio_de_dos_cifras_es_19xx_si_el_20xx_todavia_no_llego() {
		assertThat(controlar("Se operó de la vesícula en el 98.", cirugiaEn(1998, "se operó de la vesícula en el 98")).get(0).anio())
				.isEqualTo(1998);
		assertThat(controlar("Se operó de la vesícula en el 27.", cirugiaEn(1927, "se operó de la vesícula en el 27")).get(0).anio())
				.isEqualTo(1927);
		// 2027 todavia no llego (ANIO = 2026) y no es el que dice la cita.
		assertThat(controlar("Se operó de la vesícula en el 27.", cirugiaEn(2027, "se operó de la vesícula en el 27")).get(0).anio())
				.isNull();
		assertThat(controlar("Se operó de la vesícula en el 23.", cirugiaEn(2019, "se operó de la vesícula en el 23")).get(0).anio())
				.isNull();
	}

	@Test
	void el_item_con_cita_con_muletillas_y_anio_en_letras_se_carga_con_su_anio() {
		// n-mul-05
		List<ItemDeFicha> items = controlar("O sea, se operó, eh, de la vesícula, este, en el dos mil quince.",
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de vesícula", 2015, "vesícula",
						"se operó, eh, de la vesícula, este, en el dos mil quince", MODELO));

		assertThat(items).singleElement().satisfies(i -> {
			assertThat(i.anio()).isEqualTo(2015);
			assertThat(i.zona()).isEqualTo("vesícula");
		});
	}

	// ------------------------------------------------------------------ cobertura por palabras

	@Test
	void una_corrida_sin_cubrir_dentro_de_una_frase_va_a_observaciones_tal_cual() {
		// n-pa-02 con el peso no aceptado (la cita no dice el valor).
		List<ItemDeFicha> items = controlar("Pesa setenta y dos kilos y medio y mide un metro con cuarenta y cinco.",
				item(PESO, "90", "pesa setenta y dos kilos y medio"),
				item(ALTURA, "145", "mide un metro con cuarenta y cinco"));

		assertThat(campos(items)).containsExactly("ALTURA:145:MODELO",
				"OBSERVACION:Pesa setenta y dos kilos y medio:SIN_UBICAR");
	}

	@Test
	void el_segundo_hecho_de_una_frase_sin_cubrir_va_a_observaciones() {
		// n-les-03: solo el primer item.
		List<ItemDeFicha> items = controlar(
				"Se lesionó el ligamento cruzado anterior de la rodilla izquierda en 2022 y se operó en 2023.",
				new ItemDeFicha(ANTECEDENTE, "MEDICO", "lesión del ligamento cruzado anterior", 2022, "rodilla izquierda",
						"Se lesionó el ligamento cruzado anterior de la rodilla izquierda en 2022", MODELO));

		assertThat(campos(items)).containsExactly("ANTECEDENTE:lesión del ligamento cruzado anterior:MODELO",
				"OBSERVACION:se operó en 2023:SIN_UBICAR");
	}

	@Test
	void los_conectores_y_las_muletillas_no_hacen_una_observacion_por_si_solos() {
		List<ItemDeFicha> items = controlar("Tiene diabetes, y, eh, bueno, o sea, este, tiene asma.",
				item(CONDICION, "DIABETES", "Tiene diabetes"), item(CONDICION, "RESPIRATORIA", "tiene asma"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO", "CONDICION:RESPIRATORIA:MODELO");
	}

	@Test
	void una_conjuncion_entre_dos_citas_no_genera_nada() {
		List<ItemDeFicha> items = controlar("Es docente y pesa 82 kilos.",
				item(OCUPACION, "docente", "es docente"), item(PESO, "82", "pesa 82 kilos"));

		assertThat(items).extracting(ItemDeFicha::origen).containsOnly(MODELO);
	}

	@Test
	void el_tramo_no_cubierto_se_recorta_en_los_conectores_de_los_bordes_y_no_parte_palabras() {
		List<ItemDeFicha> items = controlar("Es docente y también le duele la espalda baja y toma enalapril.",
				item(OCUPACION, "docente", "es docente"), antecedente("MEDICACION", "enalapril", "toma enalapril"));

		assertThat(campos(items)).containsExactly("OCUPACION:docente:MODELO", "ANTECEDENTE:enalapril:MODELO",
				"OBSERVACION:le duele la espalda baja:SIN_UBICAR");
	}

	@Test
	void una_observacion_por_corrida_sin_duplicar_con_lo_negado_ni_con_las_frases() {
		String dictado = "Pesa 82 kilos y le duele la espalda. No es alérgico a nada.";

		List<ItemDeFicha> items = controlar(dictado, item(PESO, "82", "pesa 82 kilos"),
				antecedente("ALERGIA", "alérgico", "no es alérgico a nada"));

		assertThat(campos(items)).containsExactly("PESO:82:MODELO", "OBSERVACION:no es alérgico a nada:NEGADO",
				"OBSERVACION:le duele la espalda:SIN_UBICAR");
	}

	@Test
	void una_frase_entera_sin_cubrir_sigue_saliendo_entera() {
		List<ItemDeFicha> items = controlar("Pesa 82 kilos. Le duele la rodilla izquierda cuando camina.",
				item(PESO, "82", "pesa 82 kilos"));

		assertThat(campos(items)).containsExactly("PESO:82:MODELO",
				"OBSERVACION:Le duele la rodilla izquierda cuando camina:SIN_UBICAR");
	}

	// ------------------------------------------------------------------ S1c: dictados largos (corrida 2)

	private static final String LARGO = "Se operó de cataratas en los dos ojos en 2021, de la vesícula en 1998 y tuvo dos "
			+ "cesáreas, en 1976 y en 1980. Le pusieron dos stents hace cuatro años, en 2022, después de un infarto. "
			+ "Fuma un paquete por día, más de treinta años fumando. Tiene la presión alta.";

	@Test
	void el_valor_se_busca_en_la_frase_de_la_cita_y_no_se_exigen_las_palabras_genericas() {
		// n-largo-03: "operacion de vesicula" con la cita "de la vesicula en 1998".
		List<ItemDeFicha> vesicula = controlar(LARGO,
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "operación de vesícula", 1998, null, "de la vesícula en 1998", MODELO));
		assertThat(vesicula.get(0).campo()).isEqualTo(ANTECEDENTE);
		assertThat(vesicula.get(0).valor()).isEqualTo("operación de vesícula");
		assertThat(vesicula.get(0).anio()).isEqualTo(1998);

		// "cesarea" con la cita "en 1980", dentro de "tuvo dos cesareas, en 1976 y en 1980".
		List<ItemDeFicha> cesarea = controlar(LARGO,
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "cesárea", 1980, null, "en 1980", MODELO));
		assertThat(cesarea.get(0).valor()).isEqualTo("cesárea");
		assertThat(cesarea.get(0).anio()).isEqualTo(1980);

		// n-largo-02: "dos stents" con la cita "Le pusieron dos stents hace cuatro años, en 2022".
		List<ItemDeFicha> stents = controlar(LARGO, new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "dos stents", 2022, null,
				"Le pusieron dos stents hace cuatro años, en 2022", MODELO));
		assertThat(stents.get(0).valor()).isEqualTo("dos stents");
		assertThat(stents.get(0).anio()).isEqualTo(2022);

		// Con "despues de un infarto": la frase lo dice, se acepta.
		List<ItemDeFicha> conInfarto = controlar(LARGO, new ItemDeFicha(ANTECEDENTE, "QUIRURGICO",
				"dos stents después de un infarto", 2022, null, "Le pusieron dos stents hace cuatro años, en 2022", MODELO));
		assertThat(conInfarto.get(0).valor()).isEqualTo("dos stents después de un infarto");
	}

	@Test
	void sigue_rechazando_un_valor_con_una_palabra_con_contenido_que_la_frase_no_dice() {
		assertThat(campos(controlar(LARGO, antecedente("QUIRURGICO", "cirugía de hombro", "de la vesícula en 1998"))))
				.noneMatch(c -> c.startsWith("ANTECEDENTE"));
		assertThat(campos(controlar("Se operó de la vesícula en 1998. Tuvo un infarto.",
				antecedente("QUIRURGICO", "operación de vesícula y stents", "se operó de la vesícula en 1998"))))
				.noneMatch(c -> c.startsWith("ANTECEDENTE"));
	}

	@Test
	void las_dos_cesareas_de_anios_distintos_son_dos_items() {
		List<ItemDeFicha> items = controlar(LARGO,
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "cesárea", 1976, null, "dos cesáreas, en 1976", MODELO),
				new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "cesárea", 1980, null, "en 1980", MODELO));

		assertThat(items).filteredOn(i -> i.campo() == ANTECEDENTE).extracting(ItemDeFicha::anio).containsExactly(1976, 1980);
	}

	@Test
	void el_anio_y_la_zona_tienen_que_salir_de_la_cita_y_no_de_la_frase() {
		// En la frase pero no en la cita: se quita el atributo, el item queda.
		ItemDeFicha enLaFrase = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "cesárea", 1976, null, "dos cesáreas", MODELO);
		ItemDeFicha sinAnio = controlar(LARGO, enLaFrase).get(0);
		assertThat(sinAnio.valor()).isEqualTo("cesárea");
		assertThat(sinAnio.anio()).isNull();
		// En la cita: se conserva.
		ItemDeFicha enLaCita = new ItemDeFicha(ANTECEDENTE, "QUIRURGICO", "cesárea", 1976, null, "dos cesáreas, en 1976", MODELO);
		assertThat(controlar(LARGO, enLaCita).get(0).anio()).isEqualTo(1976);
	}

	@Test
	void n_largo_03_la_sertralina_no_hereda_el_anio_de_la_muerte_del_marido() {
		List<ItemDeFicha> items = controlar("Tuvo depresión después de que falleció su marido en 2018 y hoy toma sertralina de cincuenta.",
				new ItemDeFicha(ANTECEDENTE, "MEDICACION", "sertralina de cincuenta", 2018, null,
						"hoy toma sertralina de cincuenta", MODELO));

		assertThat(items.get(0).valor()).isEqualTo("sertralina de cincuenta");
		assertThat(items.get(0).anio()).isNull();
	}

	@Test
	void n_med_02_el_ibuprofeno_no_hereda_la_rodilla_de_otra_parte_de_la_frase() {
		List<ItemDeFicha> items = controlar("Está con ibuprofeno 600 cada ocho horas por el dolor de rodilla.",
				new ItemDeFicha(ANTECEDENTE, "MEDICACION", "ibuprofeno 600 cada ocho horas", null, "rodilla",
						"ibuprofeno 600 cada ocho horas", MODELO));

		assertThat(items.get(0).valor()).isEqualTo("ibuprofeno 600 cada ocho horas");
		assertThat(items.get(0).zona()).isNull();
	}

	@Test
	void el_tabaquismo_se_acepta_con_fuma_fumando_fumador_y_anios_fumando() {
		for (String cita : List.of("fuma", "más de treinta años fumando", "es fumador", "es fumadora", "fumando")) {
			assertThat(campos(controlar(cita + ".", antecedente("HABITO", "tabaquismo", cita)))).as(cita)
					.containsExactly("ANTECEDENTE:tabaquismo:MODELO");
		}
		assertThat(campos(controlar("Toma mate.", antecedente("HABITO", "tabaquismo", "toma mate"))))
				.noneMatch(c -> c.startsWith("ANTECEDENTE"));
		assertThat(campos(controlar("Más de treinta años fumando.", antecedente("HABITO", "fuma más de treinta años", "más de treinta años fumando"))))
				.containsExactly("ANTECEDENTE:fuma más de treinta años:MODELO");
	}

	@Test
	void cada_condicion_acepta_sus_formas_en_femenino_y_en_gerundio() {
		java.util.Map<String, List<String>> formas = java.util.Map.ofEntries(
				java.util.Map.entry("HIPERTENSION", List.of("tiene la presión alta", "es hipertensa", "es hipertenso", "con hipertensión")),
				java.util.Map.entry("DIABETES", List.of("es diabética", "es diabético", "tiene diabetes")),
				java.util.Map.entry("CARDIOPATIA", List.of("tiene una cardiopatía", "problemas del corazón", "tuvo un problema cardíaco")),
				java.util.Map.entry("MARCAPASOS", List.of("tiene marcapasos", "usa un marcapasos")),
				java.util.Map.entry("OSTEOPOROSIS", List.of("tiene osteoporosis", "es osteoporótica")),
				java.util.Map.entry("ANTICOAGULADO", List.of("está anticoagulada", "está anticoagulado", "tomando anticoagulantes", "toma sintrom")),
				java.util.Map.entry("EMBARAZO", List.of("está embarazada", "cursando un embarazo")),
				java.util.Map.entry("CANCER", List.of("tuvo cáncer", "está en tratamiento oncológico", "le sacaron un tumor")),
				java.util.Map.entry("EPILEPSIA", List.of("es epiléptica", "es epiléptico", "tiene epilepsia", "tuvo convulsiones")),
				java.util.Map.entry("RESPIRATORIA", List.of("tiene asma", "es asmática", "tiene EPOC", "tiene enfisema", "problemas respiratorios")));
		formas.forEach((codigo, citas) -> citas.forEach(cita -> assertThat(
				campos(controlar(cita + ".", item(CONDICION, codigo, cita)))).as(codigo + " / " + cita)
				.containsExactly("CONDICION:" + codigo + ":MODELO")));
	}

	@Test
	void las_condiciones_tipicas_aceptan_sus_formas() {
		java.util.Map<String, List<String>> formas = java.util.Map.of(
				"Artrosis", List.of("tiene artrosis"), "Artritis", List.of("tiene artritis"),
				"Hernia de disco", List.of("tiene una hernia de disco", "hernias"),
				"Escoliosis", List.of("tiene escoliosis"), "Fibromialgia", List.of("tiene fibromialgia"),
				"Prótesis / implante", List.of("le colocaron una prótesis", "tiene un implante"),
				"Celiaquía", List.of("es celíaca", "tiene celiaquía"),
				"Depresión / ansiedad", List.of("tuvo depresión", "está deprimida", "tiene ansiedad", "es muy ansiosa"));
		formas.forEach((nombre, citas) -> citas.forEach(cita -> assertThat(
				campos(controlar(cita + ".", item(CONDICION, nombre, cita)))).as(nombre + " / " + cita)
				.containsExactly("CONDICION:" + nombre + ":MODELO")));
	}

	@Test
	void un_tramo_con_un_anio_suelto_se_pega_al_tramo_previo_de_su_frase() {
		// n-largo-02: "Le pusieron dos stents hace cuatro" y "en 2022" quedaban por separado.
		String dictado = "Tiene diabetes desde hace ocho años. Le pusieron dos stents hace cuatro años, en 2022, después de un infarto.";

		List<ItemDeFicha> items = controlar(dictado, item(CONDICION, "DIABETES", "Tiene diabetes desde hace ocho años"),
				item(OBSERVACION, "después de un infarto", "después de un infarto"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO",
				"OBSERVACION:después de un infarto:MODELO",
				"OBSERVACION:Le pusieron dos stents hace cuatro años, en 2022:SIN_UBICAR");
	}

	@Test
	void las_etiquetas_y_las_muletillas_puras_no_son_una_observacion() {
		String dictado = "Antecedentes: tiene diabetes. El paciente es jubilado. Eh, bueno.";

		List<ItemDeFicha> items = controlar(dictado, item(CONDICION, "DIABETES", "tiene diabetes"),
				item(OCUPACION, "jubilado", "jubilado"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO", "OCUPACION:jubilado:MODELO");
	}

	@Test
	void el_verbo_generico_o_conector_pegado_a_una_cita_de_su_frase_se_descarta() {
		// n-largo-02: "reconoce que" antes de la cita.
		List<ItemDeFicha> items = controlar("Reconoce que subió doce kilos en los últimos dos años.",
				item(OBSERVACION, "subió doce kilos en los últimos dos años", "subió doce kilos en los últimos dos años"));

		assertThat(campos(items)).containsExactly("OBSERVACION:subió doce kilos en los últimos dos años:MODELO");
	}

	@Test
	void los_modificadores_que_cambian_el_sentido_nunca_se_descartan() {
		// n-largo-01/02/03: "mas o menos" tras "come y duerme como siempre".
		List<ItemDeFicha> items = controlar("Dice que come y duerme como siempre, más o menos.",
				item(OBSERVACION, "come y duerme", "come y duerme"));

		assertThat(campos(items)).anySatisfy(c -> assertThat(c).startsWith("OBSERVACION:").endsWith(":SIN_UBICAR")
				.contains("más o menos"));
	}

	@Test
	void que_viene_se_pega_a_su_frase_y_no_se_pierde() {
		// n-largo-01: "la autorizacion la trae la semana que viene".
		List<ItemDeFicha> items = controlar("Tiene obra social, la autorización la trae la semana que viene.",
				item(OBSERVACION, "Tiene obra social", "Tiene obra social"));

		assertThat(campos(items)).anySatisfy(c -> assertThat(c).contains("semana que viene"));
	}

	@Test
	void un_tramo_de_verbo_generico_suelto_no_es_una_observacion_pero_lo_que_tiene_contenido_si() {
		// n-largo-03: "Le colocaron una" quedaba suelto antes de la cita de la protesis.
		String dictado = "Le colocaron una prótesis total de cadera derecha en 2019 y le hicieron la rehabilitación en otro lugar, quedó muy conforme.";

		List<ItemDeFicha> items = controlar(dictado,
				item(CONDICION, "Prótesis / implante", "prótesis total de cadera derecha en 2019"));

		assertThat(campos(items)).containsExactly("CONDICION:Prótesis / implante:MODELO",
				"OBSERVACION:le hicieron la rehabilitación en otro lugar, quedó muy conforme:SIN_UBICAR");
	}

	@Test
	void un_tramo_con_un_numero_sin_vecino_no_se_pierde() {
		List<ItemDeFicha> items = controlar("Tiene diabetes. En 2022.", item(CONDICION, "DIABETES", "Tiene diabetes"));

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:MODELO", "OBSERVACION:En 2022:SIN_UBICAR");
	}

	// ------------------------------------------------------------------ condiciones negadas

	private static ItemDeFicha condicionNegadaDelModelo(String codigo, String cita) {
		return new ItemDeFicha(CONDICION, null, codigo, null, null, cita, NEGADO);
	}

	private static List<String> conCita(List<ItemDeFicha> items) {
		return items.stream().map(i -> i.campo() + ":" + i.valor() + ":" + i.origen() + ":" + i.cita()).toList();
	}

	@Test
	void una_condicion_negada_sin_cubrir_vuelve_como_condicion_negada_y_no_va_a_observaciones() {
		assertThat(conCita(controlar("No tiene hipertensión.")))
				.containsExactly("CONDICION:HIPERTENSION:NEGADO:No tiene hipertensión");
		assertThat(conCita(controlar("No es hipertenso.")))
				.containsExactly("CONDICION:HIPERTENSION:NEGADO:No es hipertenso");
		assertThat(conCita(controlar("Niega diabetes.")))
				.containsExactly("CONDICION:DIABETES:NEGADO:Niega diabetes");
		assertThat(conCita(controlar("Sin marcapasos.")))
				.containsExactly("CONDICION:MARCAPASOS:NEGADO:Sin marcapasos");
		assertThat(conCita(controlar("No tiene la presión alta.")))
				.containsExactly("CONDICION:HIPERTENSION:NEGADO:No tiene la presión alta");
		assertThat(conCita(controlar("No tiene artrosis.")))
				.containsExactly("CONDICION:Artrosis:NEGADO:No tiene artrosis");
	}

	@Test
	void varias_condiciones_negadas_en_una_frase_son_un_item_cada_una() {
		assertThat(campos(controlar("No tiene diabetes ni asma.")))
				.containsExactly("CONDICION:DIABETES:NEGADO", "CONDICION:RESPIRATORIA:NEGADO");
		assertThat(campos(controlar("No tiene diabetes, hipertensión ni asma.")))
				.containsExactly("CONDICION:DIABETES:NEGADO", "CONDICION:HIPERTENSION:NEGADO",
						"CONDICION:RESPIRATORIA:NEGADO");
	}

	@Test
	void la_condicion_negada_que_propone_el_modelo_vuelve_como_condicion_negada() {
		assertThat(conCita(controlar("Pesa 82 kilos. No es hipertenso.", item(PESO, "82", "pesa 82 kilos"),
				condicionNegadaDelModelo("HIPERTENSION", "No es hipertenso"))))
				.containsExactly("PESO:82:MODELO:pesa 82 kilos", "CONDICION:HIPERTENSION:NEGADO:No es hipertenso");
	}

	@Test
	void la_condicion_negada_que_el_modelo_manda_sin_marcar_tambien_se_reconoce() {
		// Antes iba a observaciones como NEGADO: ahora es una condicion negada.
		assertThat(campos(controlar("No tiene hipertensión.", item(CONDICION, "HIPERTENSION", "no tiene hipertensión"))))
				.containsExactly("CONDICION:HIPERTENSION:NEGADO");
		assertThat(campos(controlar("No tiene hipertensión.", item(OBSERVACION, "no tiene hipertensión",
				"no tiene hipertensión"))))
				.containsExactly("CONDICION:HIPERTENSION:NEGADO");
	}

	@Test
	void si_el_modelo_dice_negado_y_la_cita_no_lo_niega_no_se_carga_como_afirmada() {
		List<ItemDeFicha> items = controlar("Tiene diabetes.", condicionNegadaDelModelo("DIABETES", "Tiene diabetes"));

		assertThat(campos(items)).containsExactly("OBSERVACION:Tiene diabetes:SIN_UBICAR");
	}

	@Test
	void la_negacion_de_un_familiar_no_saca_la_condicion_del_paciente() {
		assertThat(campos(controlar("El padre no es diabético.")))
				.containsExactly("OBSERVACION:El padre no es diabético:SIN_UBICAR");
		assertThat(campos(controlar("La madre no tiene hipertensión.",
				condicionNegadaDelModelo("HIPERTENSION", "no tiene hipertensión"))))
				.noneMatch(c -> c.startsWith("CONDICION"));
	}

	@Test
	void una_duda_no_es_una_negacion() {
		assertThat(campos(controlar("No sé si tiene presión alta.")))
				.containsExactly("OBSERVACION:No sé si tiene presión alta:SIN_UBICAR");
		assertThat(campos(controlar("Creo que no es diabético.")))
				.containsExactly("OBSERVACION:Creo que no es diabético:SIN_UBICAR");
		assertThat(campos(controlar("No se acuerda si tiene asma.")))
				.containsExactly("OBSERVACION:No se acuerda si tiene asma:SIN_UBICAR");
	}

	@Test
	void lo_negado_que_no_es_una_condicion_de_la_lista_sigue_en_observaciones() {
		assertThat(campos(controlar("No es alérgico a nada.", antecedente("ALERGIA", "alérgico", "no es alérgico a nada"))))
				.containsExactly("OBSERVACION:no es alérgico a nada:NEGADO");
		assertThat(campos(controlar("Nunca fumó.", antecedente("HABITO", "fumó", "nunca fumó"))))
				.containsExactly("OBSERVACION:nunca fumó:NEGADO");
	}

	@Test
	void un_negador_que_no_alcanza_a_la_condicion_no_la_niega() {
		assertThat(campos(controlar("No camina bien y tiene diabetes.")))
				.doesNotContain("CONDICION:DIABETES:NEGADO");
		assertThat(campos(controlar("No, tiene diabetes.")))
				.doesNotContain("CONDICION:DIABETES:NEGADO");
		assertThat(campos(controlar("En esa época no fumaba.")))
				.noneMatch(c -> c.startsWith("CONDICION"));
	}

	@Test
	void lo_que_el_tramo_dice_ademas_de_la_negacion_sigue_en_observaciones() {
		List<ItemDeFicha> items = controlar("No tiene diabetes y le duele la rodilla.");

		assertThat(campos(items)).containsExactly("CONDICION:DIABETES:NEGADO",
				"OBSERVACION:le duele la rodilla:SIN_UBICAR");
	}

	@Test
	void lo_dicho_entre_dos_negaciones_no_se_pierde() {
		List<ItemDeFicha> items = controlar("No tiene diabetes, no tiene problemas del corazón, que lo aclaro porque "
				+ "se lo preguntó la médica, y no tiene marcapasos.");

		assertThat(conCita(items)).containsExactly(
				"CONDICION:DIABETES:NEGADO:No tiene diabetes, no tiene problemas del corazón",
				"CONDICION:CARDIOPATIA:NEGADO:No tiene diabetes, no tiene problemas del corazón",
				"CONDICION:MARCAPASOS:NEGADO:no tiene marcapasos",
				"OBSERVACION:que lo aclaro porque se lo preguntó la médica:SIN_UBICAR:que lo aclaro porque se lo preguntó la médica");
	}

	// ------------------------------------------------------------------ veces por semana

	private static ItemDeFicha detalle(String valor, Integer veces, String cita) {
		return new ItemDeFicha(DETALLE_ACTIVIDAD, null, valor, null, null, cita, MODELO, veces);
	}

	private static Integer veces(String dictado, ItemDeFicha detalle) {
		return controlar(dictado, detalle).stream().filter(i -> i.campo() == DETALLE_ACTIVIDAD)
				.findFirst().orElseThrow().vecesPorSemana();
	}

	@Test
	void las_veces_por_semana_salen_de_la_cita_en_cifras_en_letras_o_con_su_valor_fijo() {
		assertThat(ControlDeLaFicha.frecuenciasDe("sale a caminar 3 veces por semana")).containsExactly(3);
		assertThat(ControlDeLaFicha.frecuenciasDe("sale a caminar tres veces por semana")).containsExactly(3);
		assertThat(ControlDeLaFicha.frecuenciasDe("nada dos veces a la semana")).containsExactly(2);
		assertThat(ControlDeLaFicha.frecuenciasDe("va al gimnasio una vez por semana")).containsExactly(1);
		assertThat(ControlDeLaFicha.frecuenciasDe("corre cuatro veces x semana")).containsExactly(4);
		assertThat(ControlDeLaFicha.frecuenciasDe("hace yoga cinco veces en la semana")).containsExactly(5);
		assertThat(ControlDeLaFicha.frecuenciasDe("pilates tres veces semanales")).containsExactly(3);
		assertThat(ControlDeLaFicha.frecuenciasDe("camina todos los días")).containsExactly(7);
		assertThat(ControlDeLaFicha.frecuenciasDe("entrena de lunes a viernes")).containsExactly(5);
		assertThat(ControlDeLaFicha.frecuenciasDe("nada día por medio")).containsExactly(3);
		assertThat(ControlDeLaFicha.frecuenciasDe("juega al fútbol dos o tres veces por semana")).containsExactly(2);
		assertThat(ControlDeLaFicha.frecuenciasDe("anda en bici un par de veces por semana")).containsExactly(2);
	}

	@Test
	void sin_frecuencia_dicha_no_hay_veces_por_semana() {
		assertThat(ControlDeLaFicha.frecuenciasDe("sale a caminar")).isEmpty();
		assertThat(ControlDeLaFicha.frecuenciasDe("camina tres horas")).isEmpty();
		assertThat(ControlDeLaFicha.frecuenciasDe("se lo dijeron tres veces")).isEmpty();
		assertThat(ControlDeLaFicha.frecuenciasDe("una vez por mes")).isEmpty();
	}

	@Test
	void las_veces_por_semana_que_la_cita_dice_quedan_en_el_detalle() {
		assertThat(veces("Sale a caminar tres veces por semana.",
				detalle("sale a caminar", 3, "sale a caminar tres veces por semana"))).isEqualTo(3);
		assertThat(veces("Camina todos los días.", detalle("camina", 7, "camina todos los días"))).isEqualTo(7);
		assertThat(veces("Juega al fútbol dos o tres veces por semana.",
				detalle("fútbol", 2, "juega al fútbol dos o tres veces por semana"))).isEqualTo(2);
	}

	@Test
	void una_cita_sin_frecuencia_deja_el_detalle_sin_veces_por_semana() {
		assertThat(veces("Hace natación.", detalle("natación", null, "hace natación"))).isNull();
		assertThat(veces("Hace natación.", detalle("natación", 3, "hace natación"))).isNull();
		// La frecuencia esta en el dictado pero fuera de la cita: no vale.
		assertThat(veces("Sale a caminar, tres veces por semana.", detalle("sale a caminar", 3, "sale a caminar")))
				.isNull();
	}

	@Test
	void tres_horas_no_es_una_frecuencia_y_se_quita_el_atributo_pero_no_el_item() {
		List<ItemDeFicha> items = controlar("Camina tres horas.", detalle("camina tres horas", 3, "camina tres horas"));

		assertThat(campos(items)).containsExactly("DETALLE_ACTIVIDAD:Camina tres horas:MODELO");
		assertThat(items.get(0).vecesPorSemana()).isNull();
	}

	@Test
	void ocho_veces_por_semana_esta_fuera_de_rango_y_se_quita() {
		List<ItemDeFicha> items = controlar("Entrena 8 veces por semana.",
				detalle("entrena", 8, "entrena 8 veces por semana"));

		assertThat(campos(items)).containsExactly("DETALLE_ACTIVIDAD:Entrena 8 veces por semana:MODELO");
		assertThat(items.get(0).vecesPorSemana()).isNull();
	}

	@Test
	void una_frecuencia_distinta_de_la_dicha_se_corrige_con_la_de_la_cita() {
		assertThat(veces("Juega al fútbol dos o tres veces por semana.",
				detalle("fútbol", 3, "juega al fútbol dos o tres veces por semana"))).isEqualTo(2);
		assertThat(veces("Nada día por medio.", detalle("nada", 4, "nada día por medio"))).isEqualTo(3);
	}

	@Test
	void si_el_modelo_dejo_la_frecuencia_en_el_valor_se_acepta_y_se_completa_desde_la_cita() {
		List<ItemDeFicha> items = controlar("Sale a caminar tres veces por semana.",
				detalle("sale a caminar tres veces por semana", null, "sale a caminar tres veces por semana"));

		assertThat(campos(items)).containsExactly("DETALLE_ACTIVIDAD:Sale a caminar:MODELO");
		assertThat(items.get(0).vecesPorSemana()).isEqualTo(3);
		assertThat(veces("Entrena de lunes a viernes.", detalle("entrena", null, "entrena de lunes a viernes")))
				.isEqualTo(5);
	}

	@Test
	void las_veces_por_semana_solo_van_en_el_detalle_de_la_actividad() {
		List<ItemDeFicha> items = controlar("Es docente tres veces por semana.",
				new ItemDeFicha(OCUPACION, null, "docente", null, null, "es docente tres veces por semana", MODELO, 3));

		assertThat(items.get(0).vecesPorSemana()).isNull();
	}
}
