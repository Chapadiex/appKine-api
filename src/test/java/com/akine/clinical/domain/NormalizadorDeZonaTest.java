package com.akine.clinical.domain;

import com.akine.clinical.domain.NormalizadorDeZona.ZonaYLado;
import com.akine.clinical.spi.LadoDelCaso;
import com.akine.clinical.spi.ZonaCorporal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La normalizacion de {@code sesion.dolor_zona} (V93). Los 22 primeros casos son TODOS los valores
 * distintos que habia en la base de demo el 10/12/2026 (con su {@code dolor_lateralidad}): cada
 * uno tiene que mapear. El resto son sinonimos y trampas de palabra entera.
 */
@DisplayName("Normalizador de la zona del caso")
class NormalizadorDeZonaTest {

	@ParameterizedTest(name = "{0} ({1}) -> {2} {3}")
	@CsvSource(nullValues = "NULO", value = {
			// Base de demo: los 22 valores reales.
			"hemicuerpo,NO_APLICA,HEMICUERPO,NO_APLICA",
			"columna dorsal,NO_APLICA,DORSAL,NO_APLICA",
			"columna lumbar,NO_APLICA,LUMBAR,NO_APLICA",
			"columna cervical,NO_APLICA,CERVICAL,NO_APLICA",
			"tobillo derecho,DERECHA,TOBILLO_PIE,DERECHA",
			"rodilla izquierda,IZQUIERDA,RODILLA,IZQUIERDA",
			"cadera derecha,DERECHA,CADERA,DERECHA",
			"tobillo izquierdo,IZQUIERDA,TOBILLO_PIE,IZQUIERDA",
			"rodilla derecha,DERECHA,RODILLA,DERECHA",
			"cadera izquierda,IZQUIERDA,CADERA,IZQUIERDA",
			"codo izquierdo,IZQUIERDA,CODO,IZQUIERDA",
			"muñeca derecha,DERECHA,MUNECA_MANO,DERECHA",
			"hombro derecho,DERECHA,HOMBRO,DERECHA",
			"muñeca izquierda,IZQUIERDA,MUNECA_MANO,IZQUIERDA",
			"codo derecho,DERECHA,CODO,DERECHA",
			"hombro izquierdo,IZQUIERDA,HOMBRO,IZQUIERDA",
			"ambas caderas,BILATERAL,CADERA,BILATERAL",
			"ambos tobillos,BILATERAL,TOBILLO_PIE,BILATERAL",
			"ambas muñecas,BILATERAL,MUNECA_MANO,BILATERAL",
			"ambas rodillas,BILATERAL,RODILLA,BILATERAL",
			"ambos codos,BILATERAL,CODO,BILATERAL",
			"ambos hombros,BILATERAL,HOMBRO,BILATERAL",
			// tratamiento_realizado.zona de la demo, que no esta en sesion: tambien mapea.
			"tórax,NULO,TORAX,NO_APLICA",
			// Sinonimos, mayusculas y tildes.
			"Rodilla Der.,NULO,RODILLA,NULO",
			"RODILLA DERECHA,NULO,RODILLA,DERECHA",
			"Lumbalgia,NULO,LUMBAR,NO_APLICA",
			"Cervicalgia,NULO,CERVICAL,NO_APLICA",
			"Mano izq,NULO,MUNECA_MANO,IZQUIERDA",
			"pie derecho,NULO,TOBILLO_PIE,DERECHA",
			"pierna derecha,NULO,PIERNA,DERECHA",
			"antebrazo izquierdo,NULO,ANTEBRAZO,IZQUIERDA",
			"brazo izquierdo,NULO,BRAZO,IZQUIERDA",
			"ATM,NULO,CABEZA_ATM,NULO",
			"sacroilíaca derecha,NULO,SACRO_COXIS,DERECHA",
			"rodillas derecha e izquierda,NULO,RODILLA,BILATERAL",
			// El texto no nombra el lado: se toma el de la sesion.
			"rodilla,DERECHA,RODILLA,DERECHA",
			"hombro,NULO,HOMBRO,NULO"})
	void normaliza(String texto, String ladoDeLaSesion, ZonaCorporal zona, LadoDelCaso lado) {
		assertThat(NormalizadorDeZona.normalizar(texto, ladoDeLaSesion))
				.contains(new ZonaYLado(zona, lado));
	}

	@Test
	@DisplayName("Palabra entera: pierna no es pie y antebrazo no es brazo")
	void palabraEntera() {
		assertThat(NormalizadorDeZona.normalizar("pierna", null)).get()
				.extracting(ZonaYLado::zona).isEqualTo(ZonaCorporal.PIERNA);
		assertThat(NormalizadorDeZona.normalizar("antebrazo", null)).get()
				.extracting(ZonaYLado::zona).isEqualTo(ZonaCorporal.ANTEBRAZO);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"   ", "dolor difuso", "zona operada", "xyz"})
	@DisplayName("Lo que no se reconoce queda sin zona, sin inventar nada")
	void sinZona(String texto) {
		assertThat(NormalizadorDeZona.normalizar(texto, "DERECHA")).isEmpty();
	}
}
