package com.akine.clinical.domain;

import com.akine.clinical.domain.exception.ActividadesDelCasoCompletasException;
import com.akine.clinical.domain.exception.CasoClinicoCerradoException;
import com.akine.clinical.spi.LadoDeLaMedida;
import com.akine.clinical.spi.LadoDelCaso;
import com.akine.clinical.spi.ZonaCorporal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Dominio de zona del caso, metas y actividades (V93, V95, V96). */
@DisplayName("Zona, metas y actividades del caso")
class SeguimientoDelCasoDominioTest {

	private static final Instant AHORA = Instant.parse("2026-12-10T12:00:00Z");

	@Test
	@DisplayName("Hasta 3 actividades vivas: la cuarta se rechaza, sacar una deja lugar")
	void topeDeTresActividades() {
		List<ActividadDelCaso> vivas = new ArrayList<>();
		for (String nombre : List.of("Subir escaleras", "Correr", "Agacharse")) {
			vivas.add(ActividadDelCaso.nueva(1L, 41L, nombre, 11L, vivas));
		}
		assertThat(vivas).extracting(ActividadDelCaso::getOrden).containsExactly(1, 2, 3);

		assertThatThrownBy(() -> ActividadDelCaso.nueva(1L, 41L, "Saltar", 11L, vivas))
				.isInstanceOf(ActividadesDelCasoCompletasException.class)
				.hasMessageContaining("3 actividades");

		vivas.get(1).sacar(AHORA);
		ActividadDelCaso cuarta = ActividadDelCaso.nueva(1L, 41L, "Saltar", 11L, vivas);
		assertThat(cuarta.getOrden()).isEqualTo(4);
	}

	@Test
	@DisplayName("La actividad exige nombre de hasta 80 y compara sin mayusculas ni tildes")
	void nombreDeLaActividad() {
		assertThatThrownBy(() -> ActividadDelCaso.nueva(1L, 41L, "  ", 11L, List.of()))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ActividadDelCaso.nueva(1L, 41L, "x".repeat(81), 11L, List.of()))
				.isInstanceOf(IllegalArgumentException.class);

		ActividadDelCaso actividad = ActividadDelCaso.nueva(1L, 41L, " Caminar rápido ", 11L, List.of());
		assertThat(actividad.getNombre()).isEqualTo("Caminar rápido");
		assertThat(actividad.seLlama("CAMINAR RAPIDO")).isTrue();
		assertThat(actividad.seLlama("Caminar")).isFalse();
	}

	@Test
	@DisplayName("Una actividad sacada no se renombra, y sacarla dos veces no cambia la baja")
	void actividadSacada() {
		ActividadDelCaso actividad = ActividadDelCaso.nueva(1L, 41L, "Correr", 11L, List.of());
		actividad.sacar(AHORA);
		actividad.sacar(AHORA.plusSeconds(60));
		assertThat(actividad.getDeletedAt()).isEqualTo(AHORA);
		assertThatThrownBy(() -> actividad.renombrar("Trotar")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("La meta sin lado es NO_APLICA, exige valor y se edita mientras esta viva")
	void meta() {
		MetaDelCaso meta = new MetaDelCaso(1L, 41L, 12L, null, new BigDecimal("120"), null, 11L);
		assertThat(meta.getLateralidad()).isEqualTo(LadoDeLaMedida.NO_APLICA);
		assertThatThrownBy(() -> new MetaDelCaso(1L, 41L, 12L, LadoDeLaMedida.DERECHA, null, null, 11L))
				.isInstanceOf(IllegalArgumentException.class);

		meta.cambiar(new BigDecimal("110"), LocalDate.of(2027, 1, 15));
		assertThat(meta.getValor()).isEqualByComparingTo("110");
		assertThat(meta.getFechaObjetivo()).isEqualTo(LocalDate.of(2027, 1, 15));

		meta.sacar(AHORA);
		assertThat(meta.estaViva()).isFalse();
		assertThatThrownBy(() -> meta.cambiar(BigDecimal.ONE, null)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("El caso se ubica con zona y lado; lado sin zona no; cerrado no se reubica")
	void zonaDelCaso() {
		CasoClinico caso = new CasoClinico(1L, 88L, 1, 4L, 7L, "Gonalgia", null, AHORA, 11L);
		assertThat(caso.getZona()).isNull();

		assertThat(caso.ubicar(ZonaCorporal.RODILLA, LadoDelCaso.DERECHA)).isTrue();
		assertThat(caso.ubicar(ZonaCorporal.RODILLA, LadoDelCaso.DERECHA)).isFalse();
		assertThat(caso.getZona()).isEqualTo(ZonaCorporal.RODILLA);
		assertThat(caso.getLateralidad()).isEqualTo(LadoDelCaso.DERECHA);

		assertThatThrownBy(() -> caso.ubicar(null, LadoDelCaso.IZQUIERDA))
				.isInstanceOf(IllegalArgumentException.class);

		caso.cerrar("Alta", AHORA, 11L);
		assertThatThrownBy(() -> caso.ubicar(ZonaCorporal.HOMBRO, null))
				.isInstanceOf(CasoClinicoCerradoException.class);
	}
}
