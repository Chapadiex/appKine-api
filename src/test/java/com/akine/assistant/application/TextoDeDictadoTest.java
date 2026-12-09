package com.akine.assistant.application;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Los casos de {@code conNumerosEnCifras} del front ({@code dictado-de-ficha.spec.ts}). */
class TextoDeDictadoTest {

	@ParameterizedTest(name = "«{0}» → «{1}»")
	@CsvSource(delimiter = '|', value = {
			"setenta y dos kilos|72 kilos",
			"dos veces por semana|2 veces por semana",
			"una vez por semana|1 vez por semana",
			"ciento quince|115",
			"veintidós años|22 años",
			"dieciséis|16",
			"tiene una hernia y un hijo|tiene una hernia y un hijo",
			"todos los días|todos los días",
			"mide un metro sesenta|mide 1 metro 60"})
	void pasa_a_cifras_lo_mismo_que_el_front(String texto, String esperado) {
		assertThat(TextoDeDictado.conNumerosEnCifras(texto)).isEqualTo(esperado);
	}

	@Test
	void normaliza_tildes_mayusculas_puntuacion_y_numeros() {
		assertThat(TextoDeDictado.normalizar("  Pesa SETENTA y dos kilos,   es Alérgico!  "))
				.isEqualTo("pesa 72 kilos es alergico");
	}

	@Test
	void la_altura_con_o_sin_contexto_da_lo_mismo() {
		assertThat(TextoDeDictado.normalizar("mide uno ochenta y cuatro"))
				.isEqualTo("mide 1 84");
		assertThat(TextoDeDictado.normalizar("uno ochenta y cuatro")).isEqualTo("1 84");
	}

	@Test
	void los_anios_en_letras_son_una_sola_cifra() {
		assertThat(TextoDeDictado.normalizar("en el dos mil quince")).isEqualTo("en el 2015");
		assertThat(TextoDeDictado.normalizar("mil novecientos ochenta")).isEqualTo("1980");
		assertThat(TextoDeDictado.conNumerosEnCifras("dos mil quince")).isEqualTo("2015");
		assertThat(TextoDeDictado.normalizar("en 20-25")).isEqualTo("en 20 25");
	}

	@Test
	void las_unidades_saben_donde_esta_cada_palabra_en_el_texto_original() {
		String texto = "Pesa setenta y dos kilos, Mide UN metro.";

		var unidades = TextoDeDictado.unidades(texto);

		assertThat(unidades).extracting(TextoDeDictado.Unidad::palabra)
				.containsExactly("pesa", "72", "kilos", "mide", "1", "metro");
		assertThat(texto.substring(unidades.get(1).inicio(), unidades.get(1).fin())).isEqualTo("setenta y dos");
		assertThat(texto.substring(unidades.get(3).inicio(), unidades.get(3).fin())).isEqualTo("Mide");
	}

	@Test
	void las_unidades_dan_lo_mismo_que_la_normalizacion_de_siempre() {
		for (String texto : List.of("Pesa SETENTA y dos kilos,   es Alérgico!", "mide uno ochenta y cuatro",
				"tiene una hernia y un hijo", "una vez por semana", "veintidós años", "ciento quince",
				"1,84 de altura", "O sea, eh, nada")) {
			String esperado = TextoDeDictado.sinTildes(TextoDeDictado.conNumerosEnCifras(texto))
					.replaceAll("[^a-z0-9]+", " ").strip().replaceAll("\\b(?:un|uno|una)\\b", "1");
			assertThat(TextoDeDictado.normalizar(texto)).as(texto).isEqualTo(esperado);
		}
	}
}
