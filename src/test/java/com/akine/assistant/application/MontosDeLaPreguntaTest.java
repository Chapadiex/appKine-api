package com.akine.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MontosDeLaPreguntaTest {
	@Test
	void extrae_importes_en_cifras_y_palabras() {
		for (String texto : List.of("15000", "15.000", "$ 15.000", "15 mil", "quince mil")) {
			assertThat(MontosDeLaPregunta.extraer(texto)).anyMatch(n -> n.compareTo(new BigDecimal("15000")) == 0);
		}
		assertThat(MontosDeLaPregunta.extraer("15000,50")).containsExactly(new BigDecimal("15000.50"));
		assertThat(MontosDeLaPregunta.extraer("1,5 millones")).containsExactly(new BigDecimal("1500000.0"));
		assertThat(MontosDeLaPregunta.extraer("dos mil quinientos")).containsExactly(new BigDecimal("2500"));
		assertThat(MontosDeLaPregunta.extraer("treinta y cinco mil")).containsExactly(new BigDecimal("35000"));
	}

	@Test
	void solo_usa_historial_en_continuacion_explicita() {
		var entrada = Map.<String, Object>of("tipo", "PAGO", "monto", 15000);
		var historial = List.of(new TurnoPrevio("pagó quince mil", "¿Confirmás?", List.of()));
		assertThat(MontosDeLaPregunta.permitido(entrada, "sí", historial)).isTrue();
		assertThat(MontosDeLaPregunta.permitido(entrada, "eliminá sus deudas", historial)).isFalse();
		assertThat(MontosDeLaPregunta.permitido(Map.of("tipo", "PAGO"), "hola", historial)).isFalse();
	}

	@Test
	void reconoceLunfardoYAbreviatura() {
		for (String texto : List.of("7 lucas", "siete lucas", "7k", "7 k"))
			assertThat(MontosDeLaPregunta.extraer(texto)).containsExactly(new BigDecimal("7000"));
		assertThat(MontosDeLaPregunta.extraer("una luca")).containsExactly(new BigDecimal("1000"));
	}

	@Test
	void lucas_solo_es_un_nombre_no_un_monto() {
		org.assertj.core.api.Assertions.assertThat(MontosDeLaPregunta.extraer("Lucas pagó en efectivo")).isEmpty();
		org.assertj.core.api.Assertions.assertThat(MontosDeLaPregunta.extraer("Lucas dejó 15 lucas"))
				.containsExactly(new java.math.BigDecimal("15000"));
	}
}
