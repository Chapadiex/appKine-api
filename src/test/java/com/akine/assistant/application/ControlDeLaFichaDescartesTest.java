package com.akine.assistant.application;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static com.akine.assistant.application.CampoDeFicha.*;
import static com.akine.assistant.application.OrigenDeItemDeFicha.MODELO;
import static com.akine.assistant.application.OrigenDeItemDeFicha.SIN_UBICAR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Lo que el control descarta no se lleva lo dicho: un item que no sale (duplicado, correccion, detalle de
 * la actividad que no entra...) deja su cita sin cubrir y vuelve a observaciones. Y varias actividades se
 * unen en un solo detalle (corrida v8 con la API real, casos n-largo-01 y n-largo-03).
 */
class ControlDeLaFichaDescartesTest {

	private static final int ANIO = 2026;

	private static ItemDeFicha item(CampoDeFicha campo, String valor, String cita) {
		return new ItemDeFicha(campo, null, valor, null, null, cita, MODELO);
	}

	private static ItemDeFicha detalle(String valor, Integer veces, String cita) {
		return new ItemDeFicha(DETALLE_ACTIVIDAD, null, valor, null, null, cita, MODELO, veces);
	}

	private static List<ItemDeFicha> controlar(String dictado, ItemDeFicha... items) {
		return ControlDeLaFicha.controlar(dictado, List.of(items), ANIO).items();
	}

	private static List<ItemDeFicha> detalles(List<ItemDeFicha> items) {
		return items.stream().filter(i -> i.campo() == DETALLE_ACTIVIDAD).toList();
	}

	// ------------------------------------------------------------------ casos reales (v8)

	@Test
	void n_largo_03_las_dos_actividades_quedan_en_un_solo_detalle_con_la_frecuencia_de_la_que_la_dice() {
		String dictado = "Pesa sesenta y dos kilos y medio y mide un metro cincuenta y seis. Hace actividad física regular, "
				+ "camina cuarenta minutos todos los días y los martes y jueves va a gimnasia para adultos mayores en "
				+ "el club del barrio. Tiene osteoporosis desde 2015.";

		List<ItemDeFicha> items = controlar(dictado,
				item(ACTIVIDAD, "REGULAR", "Hace actividad física regular"),
				detalle("camina cuarenta minutos", 7, "camina cuarenta minutos todos los días"),
				detalle("gimnasia para adultos mayores en el club del barrio", null,
						"los martes y jueves va a gimnasia para adultos mayores en el club del barrio"),
				item(CONDICION, "OSTEOPOROSIS", "Tiene osteoporosis desde 2015"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor, ItemDeFicha::vecesPorSemana, ItemDeFicha::cita)
				.containsExactly(tuple("camina cuarenta minutos, gimnasia para adultos mayores en el club del barrio", 7,
						"camina cuarenta minutos todos los días y los martes y jueves va a gimnasia para adultos mayores en "
								+ "el club del barrio"));
		assertThat(items).noneMatch(i -> i.origen() == SIN_UBICAR && i.valor().contains("gimnasia"));
	}

	@Test
	void n_largo_01_la_pileta_no_se_pierde_queda_en_el_detalle_junto_a_la_caminata() {
		String dictado = "Eh, en cuanto a la actividad física, es ocasional: camina de vez en cuando con una amiga los "
				+ "domingos a la mañana y en el verano va a la pileta, pero nada sostenido, ni siquiera una vez por semana.";

		List<ItemDeFicha> items = controlar(dictado,
				item(ACTIVIDAD, "OCASIONAL", "es ocasional"),
				detalle("camina con una amiga los domingos", null,
						"camina de vez en cuando con una amiga los domingos a la mañana"),
				detalle("va a la pileta", null, "en el verano va a la pileta"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor, ItemDeFicha::vecesPorSemana)
				.containsExactly(tuple("camina con una amiga los domingos, va a la pileta", null));
		assertThat(items).filteredOn(i -> i.origen() == MODELO).extracting(ItemDeFicha::campo)
				.containsExactly(ACTIVIDAD, DETALLE_ACTIVIDAD);
	}

	@Test
	void el_detalle_unido_que_ya_propone_el_modelo_pasa_como_esta() {
		String dictado = "Camina cuarenta minutos todos los días y los martes y jueves va a gimnasia para adultos mayores en el club.";

		List<ItemDeFicha> items = controlar(dictado, detalle("camina, gimnasia para adultos mayores en el club", null,
				"Camina cuarenta minutos todos los días y los martes y jueves va a gimnasia para adultos mayores en el club"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor, ItemDeFicha::vecesPorSemana)
				.containsExactly(tuple("camina, gimnasia para adultos mayores en el club", 7));
		assertThat(items).noneMatch(i -> i.origen() == SIN_UBICAR);
	}

	// ------------------------------------------------------------------ frecuencias al unir

	@Test
	void con_frecuencias_distintas_van_en_el_valor_como_se_dijeron_y_sin_veces_por_semana() {
		String dictado = "Camina todos los días y va al gimnasio tres veces por semana.";

		List<ItemDeFicha> items = controlar(dictado, detalle("camina", 7, "Camina todos los días"),
				detalle("va al gimnasio", 3, "va al gimnasio tres veces por semana"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor, ItemDeFicha::vecesPorSemana)
				.containsExactly(tuple("camina todos los días, va al gimnasio tres veces por semana", null));
		assertThat(items).noneMatch(i -> i.origen() == SIN_UBICAR);
	}

	@Test
	void con_la_misma_frecuencia_en_las_dos_queda_esa() {
		String dictado = "Nada dos veces por semana y juega al tenis dos veces por semana.";

		List<ItemDeFicha> items = controlar(dictado, detalle("nada", 2, "Nada dos veces por semana"),
				detalle("juega al tenis", 2, "juega al tenis dos veces por semana"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor, ItemDeFicha::vecesPorSemana)
				.containsExactly(tuple("nada, juega al tenis", 2));
	}

	@Test
	void el_orden_del_valor_es_el_dictado_aunque_el_modelo_las_mande_al_reves() {
		String dictado = "Juega al fútbol y nada en el club.";

		List<ItemDeFicha> items = controlar(dictado, detalle("nada en el club", null, "nada en el club"),
				detalle("juega al fútbol", null, "Juega al fútbol"));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor).containsExactly("juega al fútbol, nada en el club");
	}

	@Test
	void la_actividad_que_no_entra_en_el_largo_del_detalle_vuelve_a_observaciones() {
		String larga = "camina por la costanera con sus amigas del barrio hasta llegar a la plaza del centro";
		String otra = "hace yoga con una profesora particular en el living de su casa";
		String dictado = larga + " y " + otra + ".";

		List<ItemDeFicha> items = controlar(dictado, detalle(larga, null, larga), detalle(otra, null, otra));

		assertThat(detalles(items)).extracting(ItemDeFicha::valor).containsExactly(larga);
		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.anyMatch(v -> v.contains("yoga con una profesora particular"));
	}

	// ------------------------------------------------------------------ descartes

	@Test
	void la_ocupacion_reemplazada_por_otra_vuelve_a_observaciones() {
		List<ItemDeFicha> items = controlar("Es docente. Trabaja de cajera en un supermercado.",
				item(OCUPACION, "docente", "Es docente"), item(OCUPACION, "cajera", "Trabaja de cajera en un supermercado"));

		assertThat(items).extracting(ItemDeFicha::campo, ItemDeFicha::valor, ItemDeFicha::origen)
				.containsExactly(tuple(OCUPACION, "cajera", MODELO), tuple(OBSERVACION, "Es docente", SIN_UBICAR));
	}

	@Test
	void el_duplicado_con_la_misma_cita_no_se_repite_en_observaciones() {
		List<ItemDeFicha> items = controlar("Es docente.", item(OCUPACION, "docente", "Es docente"),
				item(OCUPACION, "Docente", "es docente"));

		assertThat(items).extracting(ItemDeFicha::campo, ItemDeFicha::valor).containsExactly(tuple(OCUPACION, "docente"));
	}

	@Test
	void el_duplicado_con_una_cita_que_dice_mas_deja_lo_demas_en_observaciones() {
		List<ItemDeFicha> items = controlar("Toma enalapril. Enalapril de diez por la noche.",
				new ItemDeFicha(ANTECEDENTE, "MEDICACION", "enalapril", null, null, "Toma enalapril", MODELO),
				new ItemDeFicha(ANTECEDENTE, "MEDICACION", "enalapril", null, null, "Enalapril de diez por la noche", MODELO));

		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.anyMatch(v -> v.contains("por la noche"));
	}

	// ------------------------------------------------------------------ propiedad

	private static final List<CampoDeFicha> CAMPOS = List.of(PESO, ALTURA, OCUPACION, ACTIVIDAD, DETALLE_ACTIVIDAD,
			DETALLE_ACTIVIDAD, OCUPACION, ANTECEDENTE, OTRA_CONDICION, OBSERVACION);
	private static final List<String> NIVELES = List.of("SEDENTARIO", "OCASIONAL", "REGULAR", "DEPORTISTA");
	private static final List<String> TIPOS = List.of("MEDICO", "QUIRURGICO", "ALERGIA", "MEDICACION", "HABITO");

	private static List<String> dictados() throws Exception {
		try (InputStream in = getRecurso()) {
			List<String> dictados = new ArrayList<>();
			for (JsonNode caso : JsonMapper.builder().build().readTree(in)) {
				dictados.add(caso.get("dictado").asString());
			}
			return dictados;
		}
	}

	private static InputStream getRecurso() {
		return ControlDeLaFichaDescartesTest.class.getResourceAsStream("/dictado-ficha/dictados-de-prueba.json");
	}

	/** Las palabras que la cobertura no puede dejar caer (las mismas que exige su propia propiedad). */
	private static boolean conContenido(String palabra) {
		return ControlDelDictado.esPalabraConContenido(palabra) && !CoberturaDeLaFicha.RELLENO.contains(palabra)
				&& !CatalogoDeLaFicha.esGenerica(palabra) && !CoberturaDeLaFicha.CONECTORES.contains(palabra);
	}

	/** Un item del campo con un valor que la cita puede sostener: asi buena parte pasa el control. */
	private static ItemDeFicha alAzar(Random azar, CampoDeFicha campo, String cita) {
		List<String> palabras = TextoDeDictado.palabras(TextoDeDictado.unidades(cita));
		String numero = palabras.stream().filter(p -> p.chars().allMatch(Character::isDigit)).findFirst()
				.orElse(String.valueOf(40 + azar.nextInt(150)));
		String texto = cita.strip().split("\\s+")[azar.nextInt(cita.strip().split("\\s+").length)];
		if (azar.nextBoolean()) {
			texto = cita.strip();
		}
		return switch (campo) {
			case PESO, ALTURA -> item(campo, numero, cita);
			case ACTIVIDAD -> item(campo, NIVELES.get(azar.nextInt(NIVELES.size())), cita);
			case DETALLE_ACTIVIDAD -> detalle(texto, azar.nextInt(4) == 0 ? 1 + azar.nextInt(7) : null, cita);
			case ANTECEDENTE -> new ItemDeFicha(ANTECEDENTE, TIPOS.get(azar.nextInt(TIPOS.size())), texto, null, null,
					cita, MODELO);
			default -> item(campo, texto, cita);
		};
	}

	@Test
	void ninguna_palabra_de_una_cita_propuesta_queda_fuera_de_la_salida() throws Exception {
		int citas = 0;
		for (String dictado : dictados()) {
			List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);
			for (long semilla = 1; semilla <= 25; semilla++) {
				Random azar = new Random(semilla * 104729 + dictado.length());
				List<ItemDeFicha> propuestos = new ArrayList<>();
				int cuantos = 2 + azar.nextInt(10);
				for (int k = 0; k < cuantos; k++) {
					int desde = azar.nextInt(unidades.size());
					int hasta = Math.min(unidades.size(), desde + 1 + azar.nextInt(8));
					String cita = dictado.substring(unidades.get(desde).inicio(), unidades.get(hasta - 1).fin());
					// Varios del mismo campo de un solo valor: lo que mas se pierde.
					CampoDeFicha campo = k > 0 && azar.nextInt(3) == 0 ? propuestos.get(k - 1).campo()
							: CAMPOS.get(azar.nextInt(CAMPOS.size()));
					propuestos.add(alAzar(azar, campo, cita));
				}

				List<ItemDeFicha> salida = ControlDeLaFicha.controlar(dictado, propuestos, ANIO).items();

				Set<String> enLaSalida = new HashSet<>();
				for (ItemDeFicha i : salida) {
					enLaSalida.addAll(TextoDeDictado.palabras(TextoDeDictado.unidades(i.cita())));
					if (i.campo() == OBSERVACION) {
						enLaSalida.addAll(TextoDeDictado.palabras(TextoDeDictado.unidades(i.valor())));
					}
				}
				for (ItemDeFicha p : propuestos) {
					citas++;
					for (String palabra : TextoDeDictado.palabras(TextoDeDictado.unidades(p.cita()))) {
						if (conContenido(palabra)) {
							assertThat(enLaSalida).as("«%s» de la cita «%s» (%s) se perdio.%nPropuestos: %s%nSalida: %s",
									palabra, p.cita(), p.campo(), propuestos, salida).contains(palabra);
						}
					}
				}
			}
		}
		assertThat(citas).isGreaterThan(1000);
	}
}
