package com.akine.encounter.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El valor de una actividad en la sesion va de 0 a 10 (V96). */
@DisplayName("Valor de una actividad en la sesion")
class SesionActividadTest {

	private static final Instant AHORA = Instant.parse("2026-12-10T12:00:00Z");

	@ParameterizedTest
	@ValueSource(ints = {0, 5, 10})
	void aceptaDeCeroADiez(int valor) {
		assertThat(new SesionActividad(1L, 120L, 3L, valor, AHORA, 11L).getValor()).isEqualTo(valor);
		assertThat(new ActividadEnmendada(3L, valor).valor()).isEqualTo(valor);
	}

	@ParameterizedTest
	@ValueSource(ints = {-1, 11, 100})
	void rechazaFueraDeRango(int valor) {
		assertThatThrownBy(() -> new SesionActividad(1L, 120L, 3L, valor, AHORA, 11L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("de 0 a 10");
		assertThatThrownBy(() -> new ActividadEnmendada(3L, valor))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("Actualizar con el mismo valor no toca nada; con otro, deja autor e instante")
	void actualizar() {
		SesionActividad valor = new SesionActividad(1L, 120L, 3L, 4, AHORA, 11L);
		assertThat(valor.actualizar(4, AHORA.plusSeconds(60), 12L)).isFalse();
		assertThat(valor.getRegistradaPorCuentaId()).isEqualTo(11L);

		assertThat(valor.actualizar(7, AHORA.plusSeconds(60), 12L)).isTrue();
		assertThat(valor.getValor()).isEqualTo(7);
		assertThat(valor.getRegistradaPorCuentaId()).isEqualTo(12L);
		assertThatThrownBy(() -> valor.actualizar(11, AHORA, 12L))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
