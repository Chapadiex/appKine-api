package com.akine.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class ProgresoDeConsultasTest {

	private Instant ahora = Instant.parse("2026-12-06T15:00:00Z");
	private final Clock reloj = new Clock() {
		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return ahora;
		}
	};
	private final ProgresoDeConsultas progreso = new ProgresoDeConsultas(reloj);

	@Test
	void guarda_los_pasos_en_orden_sin_repetir_el_mismo_seguido_y_marca_el_fin() {
		PasosDeLaConsulta pasos = progreso.abrir(4, 1, "consulta-1");
		pasos.paso("Leyendo tu consulta");
		pasos.paso("Revisando la agenda");
		pasos.paso("Revisando la agenda");
		pasos.paso("Ordenando lo que encontré");

		assertThat(progreso.de(4, 1, "consulta-1").pasos())
				.containsExactly("Leyendo tu consulta", "Revisando la agenda", "Ordenando lo que encontré");
		assertThat(progreso.de(4, 1, "consulta-1").terminada()).isFalse();

		progreso.terminar(4, 1, "consulta-1");
		pasos.paso("tarde");

		assertThat(progreso.de(4, 1, "consulta-1").terminada()).isTrue();
		assertThat(progreso.de(4, 1, "consulta-1").pasos()).doesNotContain("tarde");
	}

	@Test
	void otra_cuenta_u_otra_sede_no_ven_la_consulta() {
		progreso.abrir(4, 1, "consulta-1").paso("Buscando a Juan Pérez entre las personas de la sede");

		assertThat(progreso.de(5, 1, "consulta-1").pasos()).isEmpty();
		assertThat(progreso.de(4, 2, "consulta-1").pasos()).isEmpty();
		assertThat(progreso.de(4, 1, "otra-consulta").pasos()).isEmpty();
		assertThat(progreso.de(4, 1, null).pasos()).isEmpty();
	}

	@Test
	void sin_id_no_registra_nada_y_las_viejas_se_borran() {
		assertThat(progreso.abrir(4, 1, null)).isSameAs(PasosDeLaConsulta.NINGUNO);

		progreso.abrir(4, 1, "vieja").paso("Leyendo tu consulta");
		ahora = ahora.plus(ProgresoDeConsultas.VIDA).plus(Duration.ofSeconds(1));
		progreso.abrir(4, 1, "nueva");

		assertThat(progreso.de(4, 1, "vieja").pasos()).isEmpty();
	}

	@Test
	void con_el_tope_lleno_no_abre_mas_y_cada_una_tiene_su_tope_de_pasos() {
		for (int i = 0; i < ProgresoDeConsultas.MAX_CONSULTAS; i++) {
			progreso.abrir(4, 1, "consulta-" + i);
		}
		assertThat(progreso.abrir(4, 1, "una-mas")).isSameAs(PasosDeLaConsulta.NINGUNO);

		ProgresoDeConsultas otro = new ProgresoDeConsultas(reloj);
		PasosDeLaConsulta largos = otro.abrir(4, 1, "larga");
		for (int i = 0; i < ProgresoDeConsultas.MAX_PASOS + 10; i++) {
			largos.paso("paso " + i);
		}
		assertThat(otro.de(4, 1, "larga").pasos()).hasSize(ProgresoDeConsultas.MAX_PASOS);
	}
}
