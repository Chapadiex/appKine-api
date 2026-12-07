package com.akine.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccionesFueraDelAsistenteTest {

	private static String que(String pregunta) {
		return AccionesFueraDelAsistente.de(pregunta).map(AccionesFueraDelAsistente.Pedido::que).orElse(null);
	}

	@Test
	void los_pedidos_de_una_accion_que_el_asistente_no_hace_se_reconocen() {
		assertThat(que("Podes agendar un nuevo turno para Alvarez diego?")).isEqualTo("dar turnos");
		assertThat(que("agendale un turno a Juan Pérez el jueves")).isEqualTo("dar turnos");
		assertThat(que("Agendá un turno para María López")).isEqualTo("dar turnos");
		assertThat(que("dale turno a Hugo Sosa para mañana")).isEqualTo("dar turnos");
		assertThat(que("quiero sacar un turno para Lucas")).isEqualTo("dar turnos");
		assertThat(que("cancelá el turno de las 10 de Juan")).isEqualTo("cancelar turnos");
		assertThat(que("podrías cancelarle el turno a Marta?")).isEqualTo("cancelar turnos");
		assertThat(que("pasale... no, mové el turno de Rocío al viernes")).isEqualTo("reprogramar turnos");
		assertThat(que("necesito reprogramar el turno de Pedro")).isEqualTo("reprogramar turnos");
		assertThat(que("abrí la caja")).isEqualTo("abrir la caja");
		assertThat(que("podés cerrar la caja de hoy?")).isEqualTo("cerrar la caja");
		assertThat(que("anulá el cobro de Juan Pérez")).isEqualTo("anular ni corregir cobros");
	}

	@Test
	void las_preguntas_y_las_acciones_que_si_hace_no_se_reconocen() {
		for (String pregunta : java.util.List.of(
				"¿Cuándo hay lugar para fisioterapia esta semana?",
				"¿canceló el turno Marta Díaz?",
				"¿quién canceló turnos hoy?",
				"turnos cancelados de esta semana",
				"¿qué turnos tiene mi agenda hoy?",
				"pasame los turnos de hoy",
				"dime los turnos de mañana",
				"¿Está abierta la caja hoy?",
				"¿se cerró la caja ayer?",
				"Juan Pérez pagó 6000",
				"cargale el pago de 5000 a Sergio Molina",
				"¿Vino al turno de hoy y con quién?",
				"¿Cuánto debe María López?",
				"¿Cómo doy un turno?",
				"¿se puede reprogramar un turno?"))
			assertThat(que(pregunta)).as(pregunta).isNull();
	}
}
