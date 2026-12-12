package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.OpcionDePersona;
import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** La charla de Telegram: las ultimas 5 preguntas por cuenta y chat, en memoria, 30 minutos. */
class MemoriaDeTelegramTest {

	private static final Instant AHORA = Instant.parse("2026-12-11T12:00:00Z");
	private final MemoriaDeTelegram memoria = new MemoriaDeTelegram();

	private static RespuestaDelAsistente respuesta(String texto) {
		return new RespuestaDelAsistente(texto, null, null, null, null, null, Resultado.RESPONDIDA);
	}

	@Test
	void guarda_las_ultimas_cinco_de_la_mas_vieja_a_la_mas_nueva() {
		for (int i = 1; i <= 7; i++) {
			memoria.recordar(1, 2, 10, "Pregunta " + i, respuesta("Respuesta " + i), AHORA.plusSeconds(i));
		}

		assertThat(memoria.de(1, 2, 10, AHORA.plusSeconds(8))).extracting(TurnoPrevio::pregunta)
				.containsExactly("Pregunta 3", "Pregunta 4", "Pregunta 5", "Pregunta 6", "Pregunta 7");
	}

	@Test
	void cada_cuenta_y_cada_chat_tienen_su_charla() {
		memoria.recordar(1, 2, 10, "De Ana en privado", respuesta("ok"), AHORA);

		assertThat(memoria.de(1, 3, 10, AHORA)).isEmpty();
		assertThat(memoria.de(1, 2, 11, AHORA)).isEmpty();
		assertThat(memoria.de(9, 2, 10, AHORA)).isEmpty();
		assertThat(memoria.de(1, 2, 10, AHORA)).hasSize(1);
	}

	@Test
	void se_olvida_tras_media_hora_sin_mensajes_y_con_nueva() {
		memoria.recordar(1, 2, 10, "Algo", respuesta("ok"), AHORA);

		assertThat(memoria.de(1, 2, 10, AHORA.plus(Duration.ofMinutes(29)))).hasSize(1);
		assertThat(memoria.de(1, 2, 10, AHORA.plus(Duration.ofMinutes(31)))).isEmpty();

		memoria.recordar(1, 2, 10, "Otra", respuesta("ok"), AHORA);
		memoria.olvidar(1, 2, 10);
		assertThat(memoria.de(1, 2, 10, AHORA)).isEmpty();
	}

	@Test
	void respeta_los_topes_de_la_pantalla() {
		memoria.recordar(1, 2, 10, "p".repeat(400), respuesta("r".repeat(3000)), AHORA);

		TurnoPrevio turno = memoria.de(1, 2, 10, AHORA).getFirst();
		assertThat(turno.pregunta()).hasSize(MemoriaDeTelegram.MAX_PREGUNTA);
		assertThat(turno.respuesta()).hasSize(MemoriaDeTelegram.MAX_RESPUESTA);
	}

	@Test
	void junta_las_personas_como_la_pantalla() {
		RespuestaDelAsistente r = new RespuestaDelAsistente("Ver [Juan](/pacientes/7) y /personas/8?x=1", null,
				List.of(Map.of("persona_id", 9L), Map.of("otra", 1)), List.of(new OpcionDePersona(10L, "Juan B")),
				"/pacientes/11", null, Resultado.RESPONDIDA);

		assertThat(MemoriaDeTelegram.personasDe(r)).containsExactlyInAnyOrder(7L, 8L, 9L, 10L, 11L);
	}
}
