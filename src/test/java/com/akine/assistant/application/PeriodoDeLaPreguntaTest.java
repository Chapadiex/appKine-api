package com.akine.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PeriodoDeLaPreguntaTest {
	private final LocalDate hoy = LocalDate.of(2026, 12, 9);

	@Test
	void reconoce_expresiones_con_fecha_fija() {
		comprobar("hoy", "2026-12-09", "2026-12-09");
		comprobar("ayer", "2026-12-08", "2026-12-08");
		comprobar("mañana", "2026-12-10", "2026-12-10");
		comprobar("esta semana", "2026-12-07", "2026-12-13");
		comprobar("la semana pasada", "2026-11-30", "2026-12-06");
		comprobar("este mes", "2026-12-01", "2026-12-31");
		comprobar("el mes pasado", "2026-11-01", "2026-11-30");
		comprobar("el 2/12", "2026-12-02", "2026-12-02");
		comprobar("el 2 de diciembre", "2026-12-02", "2026-12-02");
		comprobar("qué pasó el lunes", "2026-12-07", "2026-12-07");
		comprobar("el próximo lunes", "2026-12-14", "2026-12-14");
		comprobar("en los últimos 7 días", "2026-12-03", "2026-12-09");
		assertThat(PeriodoDeLaPregunta.extraer("sin fecha", hoy)).isNull();
	}

	@Test
	void compara_avisos_y_parametros() {
		var pedido = PeriodoDeLaPregunta.extraer("el mes pasado", hoy);
		assertThat(PeriodoDeLaPregunta.consultado(Map.of(), List.of("Período consultado: últimos 30 días, del 2026-11-01 al 2026-11-30."), hoy).cubre(pedido)).isTrue();
		assertThat(PeriodoDeLaPregunta.consultado(Map.of("desde", "2026-12-01", "hasta", "2026-12-31"), List.of(), hoy).cubre(pedido)).isFalse();
	}

	private void comprobar(String expresion, String desde, String hasta) {
		assertThat(PeriodoDeLaPregunta.extraer(expresion, hoy)).isEqualTo(new PeriodoDeLaPregunta(LocalDate.parse(desde), LocalDate.parse(hasta)));
	}
}
