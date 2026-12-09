package com.akine.resource.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EtiquetasDelCatalogoTest {

	private static CatalogoConceptoView vista(Long org, String estado, boolean vigente, String motivo) {
		return new CatalogoConceptoView(1L, "PRACTICA", "GLOBAL", org, "COD-1", "Práctica uno", null,
				null, null, null, null, null, null, estado, vigente, null, motivo, 0L, null);
	}

	@Test
	@DisplayName("la plataforma y el estado se encuentran como se ven, con otras mayusculas y tildes")
	void alcance_y_estado() {
		var global = vista(null, "ACTIVO", true, null);
		var propio = vista(7L, "INACTIVO", false, "Se reemplazó");

		assertThat(EtiquetasDelCatalogo.coincide(global, "DE LA PLATAFORMA")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincide(propio, "de la plataforma")).isFalse();
		assertThat(EtiquetasDelCatalogo.coincide(propio, "de este centro")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincide(global, "activo y vigente")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincide(propio, "DADO DE BAJA")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincide(propio, "se reemplazo")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincide(global, "dado de baja")).isFalse();
	}

	@Test
	@DisplayName("solo se usa el camino en memoria si el texto coincide con alguna etiqueta")
	void camino_en_memoria() {
		assertThat(EtiquetasDelCatalogo.coincideConAlgunaEtiqueta("Plataforma")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincideConAlgunaEtiqueta("vigente")).isTrue();
		assertThat(EtiquetasDelCatalogo.coincideConAlgunaEtiqueta("kinesiología")).isFalse();
		assertThat(EtiquetasDelCatalogo.coincideConAlgunaEtiqueta(null)).isFalse();
	}
}
