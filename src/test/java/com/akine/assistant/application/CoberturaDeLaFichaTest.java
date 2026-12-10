package com.akine.assistant.application;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.akine.assistant.application.CampoDeFicha.CONDICION;
import static com.akine.assistant.application.CampoDeFicha.OBSERVACION;
import static com.akine.assistant.application.OrigenDeItemDeFicha.MODELO;
import static com.akine.assistant.application.OrigenDeItemDeFicha.NEGADO;
import static com.akine.assistant.application.OrigenDeItemDeFicha.SIN_UBICAR;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La garantia de "nada se pierde": todo tramo con contenido que no esta, por posicion, dentro de la cita de
 * un item aceptado termina en observaciones. Ver la corrida v2 de F2 (n-largo-02): "anos" y "despues de un
 * infarto" no estaban en ningun lado porque la cobertura miraba las palabras y no el lugar donde se dijeron.
 */
class CoberturaDeLaFichaTest {

	private static final int ANIO = 2026;

	private static List<ItemDeFicha> controlar(String dictado, ItemDeFicha... items) {
		return ControlDeLaFicha.controlar(dictado, List.of(items), ANIO).items();
	}

	private static ItemDeFicha observacion(String cita) {
		return new ItemDeFicha(OBSERVACION, null, cita, null, null, cita, MODELO);
	}

	// ------------------------------------------------------------------ el caso real

	private static final String FRASE_DE_LOS_STENTS = "Le pusieron dos stents hace cuatro años, en 2022, después de un "
			+ "infarto, y por eso toma aspirina de cien todos los días. El padre murió de un infarto a los cincuenta "
			+ "y ocho. Empezó hace un mes, después de cargar unas cajas.";

	@Test
	void el_texto_que_ninguna_cita_cubre_por_posicion_no_se_pierde_aunque_sus_palabras_esten_en_otras_citas() {
		// Lo que quedo aceptado en la corrida: la aspirina, el padre y "despues de cargar" (que dice "despues").
		List<ItemDeFicha> items = controlar(FRASE_DE_LOS_STENTS,
				new ItemDeFicha(CampoDeFicha.ANTECEDENTE, "MEDICACION", "aspirina de cien todos los días", null, null,
						"toma aspirina de cien todos los días", MODELO),
				new ItemDeFicha(CampoDeFicha.ANTECEDENTE, "FAMILIAR", "padre murió de un infarto a los cincuenta y ocho",
						null, null, "El padre murió de un infarto a los cincuenta y ocho", MODELO),
				observacion("después de cargar unas cajas"));

		List<String> sinUbicar = items.stream().filter(i -> i.origen() == SIN_UBICAR).map(ItemDeFicha::valor).toList();
		assertThat(String.join(" | ", sinUbicar)).contains("Le pusieron dos stents hace cuatro años, en 2022")
				.contains("después de un infarto");
	}

	@Test
	void los_tramos_de_la_frase_de_los_stents_incluyen_cada_palabra_con_contenido() {
		List<ItemDeFicha> items = controlar(FRASE_DE_LOS_STENTS,
				new ItemDeFicha(CampoDeFicha.ANTECEDENTE, "MEDICACION", "aspirina de cien todos los días", null, null,
						"toma aspirina de cien todos los días", MODELO));

		String todo = String.join(" ", items.stream().filter(i -> i.origen() == SIN_UBICAR).map(ItemDeFicha::valor).toList());
		for (String palabra : List.of("pusieron", "stents", "cuatro", "años", "2022", "después", "infarto")) {
			assertThat(todo).as(palabra).contains(palabra);
		}
	}

	// ------------------------------------------------------------------ cada cita en su lugar

	@Test
	void una_cita_que_se_dijo_dos_veces_toma_la_ocurrencia_que_no_esta_usada() {
		String dictado = "Tiene diabetes. Tiene hipertensión. Tiene diabetes tipo dos.";

		// La primera cita toma la primera ocurrencia; la segunda, la tercera frase.
		List<ItemDeFicha> items = controlar(dictado,
				new ItemDeFicha(CONDICION, null, "DIABETES", null, null, "Tiene diabetes", MODELO),
				new ItemDeFicha(CONDICION, null, "HIPERTENSION", null, null, "Tiene hipertensión", MODELO),
				new ItemDeFicha(CampoDeFicha.OBSERVACION, null, "Tiene diabetes", null, null, "Tiene diabetes", MODELO));

		// Las dos "Tiene diabetes" cubiertas; "tipo dos" queda suelto (con contenido: "tipo").
		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.containsExactly("tipo dos");
	}

	@Test
	void una_frase_repetida_cargada_una_sola_vez_deja_la_otra_ocurrencia_en_observaciones() {
		String dictado = "Toma enalapril por la mañana. Después toma enalapril por la noche.";

		List<ItemDeFicha> items = controlar(dictado,
				new ItemDeFicha(CampoDeFicha.ANTECEDENTE, "MEDICACION", "enalapril", null, null, "toma enalapril", MODELO));

		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.containsExactly("por la mañana", "Después toma enalapril por la noche");
	}

	// ------------------------------------------------------------------ observaciones legibles

	@Test
	void los_tramos_de_una_frase_separados_por_conectores_se_juntan_en_una_observacion() {
		String dictado = "Le pusieron dos stents hace cuatro años, en 2022, después de un infarto, y por eso toma aspirina de cien todos los días.";

		List<ItemDeFicha> items = controlar(dictado,
				new ItemDeFicha(CampoDeFicha.ANTECEDENTE, "MEDICACION", "aspirina de cien todos los días", null, null,
						"toma aspirina de cien todos los días", MODELO));

		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.containsExactly("Le pusieron dos stents hace cuatro años, en 2022, después de un infarto");
	}

	@Test
	void no_se_junta_lo_que_tiene_una_cita_aceptada_en_el_medio_ni_lo_de_otra_frase() {
		String dictado = "Pesa mucho, tiene diabetes, y duerme mal. Camina poco.";

		List<ItemDeFicha> items = controlar(dictado,
				new ItemDeFicha(CONDICION, null, "DIABETES", null, null, "tiene diabetes", MODELO));

		assertThat(items).filteredOn(i -> i.origen() == SIN_UBICAR).extracting(ItemDeFicha::valor)
				.containsExactly("Pesa mucho", "duerme mal", "Camina poco");
	}

	// ------------------------------------------------------------------ propiedad

	private static List<String> dictados() throws Exception {
		try (InputStream in = CoberturaDeLaFichaTest.class.getResourceAsStream("/dictado-ficha/dictados-de-prueba.json")) {
			List<String> dictados = new ArrayList<>();
			for (JsonNode caso : JsonMapper.builder().build().readTree(in)) {
				dictados.add(caso.get("dictado").asString());
			}
			return dictados;
		}
	}

	private static boolean conContenido(String palabra) {
		return ControlDelDictado.esPalabraConContenido(palabra) && !CoberturaDeLaFicha.RELLENO.contains(palabra)
				&& !CatalogoDeLaFicha.esGenerica(palabra) && !CoberturaDeLaFicha.CONECTORES.contains(palabra);
	}

	/** Los dictados con citas elegidas al azar: la lista de citas, sus posiciones y las palabras que quedan sueltas. */
	private record Caso(String dictado, List<TextoDeDictado.Unidad> unidades, List<int[]> posiciones,
			List<ItemDeFicha> aceptados, boolean[] cubierta) {
	}

	private static List<Caso> casosAlAzar() throws Exception {
		List<String> dictados = dictados();
		assertThat(dictados).hasSize(10);
		List<Caso> casos = new ArrayList<>();
		for (String dictado : dictados) {
			List<TextoDeDictado.Unidad> unidades = TextoDeDictado.unidades(dictado);
			List<String> palabras = TextoDeDictado.palabras(unidades);
			for (long semilla = 1; semilla <= 12; semilla++) {
				Random azar = new Random(semilla * 7919 + dictado.length());
				boolean[] cubierta = new boolean[unidades.size()];
				List<ItemDeFicha> aceptados = new ArrayList<>();
				List<int[]> posiciones = new ArrayList<>();
				int posicion = azar.nextInt(6);
				while (posicion < unidades.size()) {
					int fin = Math.min(unidades.size(), posicion + 3 + azar.nextInt(6));
					// Solo citas que se dicen una vez: asi la posicion real es una sola.
					if (fin - posicion >= 3 && ocurrencias(palabras, palabras.subList(posicion, fin)) == 1
							&& azar.nextInt(3) > 0) {
						aceptados.add(observacion(dictado.substring(unidades.get(posicion).inicio(), unidades.get(fin - 1).fin())));
						posiciones.add(new int[] {posicion, fin});
						for (int i = posicion; i < fin; i++) {
							cubierta[i] = true;
						}
					}
					posicion = fin + azar.nextInt(10);
				}
				casos.add(new Caso(dictado, unidades, posiciones, aceptados, cubierta));
			}
		}
		return casos;
	}

	/** Cuenta las palabras con contenido del dictado que ninguna cita cubre, por posicion. */
	private static Map<String, Integer> sinCubrir(Caso caso) {
		Map<String, Integer> faltan = new HashMap<>();
		for (int i = 0; i < caso.unidades().size(); i++) {
			String palabra = caso.unidades().get(i).palabra();
			if (!caso.cubierta()[i] && conContenido(palabra)) {
				faltan.merge(palabra, 1, Integer::sum);
			}
		}
		return faltan;
	}

	private static Map<String, Integer> palabrasDe(List<String> tramos) {
		Map<String, Integer> palabras = new HashMap<>();
		tramos.forEach(t -> TextoDeDictado.palabras(TextoDeDictado.unidades(t)).forEach(p -> palabras.merge(p, 1, Integer::sum)));
		return palabras;
	}

	@Test
	void la_cobertura_devuelve_cada_palabra_con_contenido_que_ninguna_cita_cubre_por_posicion() throws Exception {
		int comprobadas = 0;
		for (Caso caso : casosAlAzar()) {
			List<String> tramos = CoberturaDeLaFicha.sinUbicar(caso.dictado(), caso.posiciones());

			Map<String, Integer> enTramos = palabrasDe(tramos);
			for (String tramo : tramos) {
				assertThat(caso.dictado()).as("el tramo va tal cual se dijo").contains(tramo);
			}
			for (Map.Entry<String, Integer> falta : sinCubrir(caso).entrySet()) {
				assertThat(enTramos.getOrDefault(falta.getKey(), 0))
						.as("«%s» sin cubrir %d veces en: %s", falta.getKey(), falta.getValue(), caso.dictado())
						.isGreaterThanOrEqualTo(falta.getValue());
				comprobadas += falta.getValue();
			}
		}
		assertThat(comprobadas).isGreaterThan(1000);
	}

	@Test
	void con_el_control_entero_toda_palabra_con_contenido_queda_en_una_cita_o_en_una_observacion() throws Exception {
		for (Caso caso : casosAlAzar()) {
			List<ItemDeFicha> salida = ControlDeLaFicha.controlar(caso.dictado(), caso.aceptados(), ANIO).items();

			// Una condicion de la lista negada ("no tiene marcapasos") no va a observaciones: queda en su cita.
			List<String> observaciones = salida.stream()
					.filter(i -> i.origen() == SIN_UBICAR || (i.origen() == NEGADO && i.campo() == CampoDeFicha.CONDICION))
					.map(i -> i.origen() == SIN_UBICAR ? i.valor() : i.cita()).toList();
			// El control no repite una observacion igual (el mismo texto dicho dos veces sale una vez).
			Map<String, Integer> enObservaciones = palabrasDe(observaciones);
			Map<String, Integer> distintos = new HashMap<>();
			enObservaciones.keySet().forEach(p -> distintos.put(p, 1));
			for (Map.Entry<String, Integer> falta : sinCubrir(caso).entrySet()) {
				assertThat(distintos).as("«%s» sin cubrir en: %s", falta.getKey(), caso.dictado())
						.containsKey(falta.getKey());
			}
			// Y cada cita aceptada sigue en la salida: ninguna se pierde ni se pasa a otro lugar, salvo la que
			// es solo la negacion de una condicion de la lista, que vuelve como esa condicion negada.
			List<String> modelo = salida.stream().filter(i -> i.origen() == MODELO).map(ItemDeFicha::valor).toList();
			List<String> negadas = salida.stream().filter(i -> i.origen() == NEGADO && i.campo() == CampoDeFicha.CONDICION)
					.map(ItemDeFicha::cita).toList();
			List<String> distintas = caso.aceptados().stream().map(ItemDeFicha::valor).distinct().toList();
			List<String> convertidas = distintas.stream().filter(v -> !modelo.contains(v)).toList();
			for (String v : convertidas) {
				assertThat(negadas).as("«%s» no sigue en la salida", v).anyMatch(v::contains);
			}
			assertThat(modelo).hasSize(distintas.size() - convertidas.size());
		}
	}

	private static int ocurrencias(List<String> palabras, List<String> cita) {
		int veces = 0;
		for (int i = 0; i + cita.size() <= palabras.size(); i++) {
			if (palabras.subList(i, i + cita.size()).equals(cita)) {
				veces++;
			}
		}
		return veces;
	}
}
