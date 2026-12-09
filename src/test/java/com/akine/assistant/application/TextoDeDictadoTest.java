package com.akine.assistant.application;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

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
}
