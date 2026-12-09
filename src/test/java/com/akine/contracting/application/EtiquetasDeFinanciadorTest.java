package com.akine.contracting.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EtiquetasDeFinanciadorTest {

	private static FinanciadorView vista(String tipo, String estado, String motivo, Long catalogoId) {
		return new FinanciadorView(1L, "FIN-1", "Nombre", tipo, "20-1-3", "a@b.test", "123", "obs",
				estado, null, motivo, 0L, catalogoId);
	}

	@Test
	@DisplayName("tipo y estado se encuentran como se ven, con otras mayusculas y tildes")
	void tipo_y_estado() {
		var activo = vista("OBRA_SOCIAL", "ACTIVO", null, null);
		var baja = vista("ORGANISMO_PUBLICO", "INACTIVO", "Cerró la entidad", 5L);

		assertThat(EtiquetasDeFinanciador.coincide(activo, "OBRA SOCIAL")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(baja, "obra social")).isFalse();
		assertThat(EtiquetasDeFinanciador.coincide(baja, "organismo publico")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(activo, "activo")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(baja, "DADO DE BAJA")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(baja, "cerro la entidad")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(baja, "del catalogo")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincide(activo, "del catalogo")).isFalse();
	}

	@Test
	@DisplayName("el camino en memoria solo se activa con una etiqueta conocida")
	void camino_en_memoria() {
		assertThat(EtiquetasDeFinanciador.coincideConAlgunaEtiqueta("Prepaga")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincideConAlgunaEtiqueta("dado de baja")).isTrue();
		assertThat(EtiquetasDeFinanciador.coincideConAlgunaEtiqueta("zzzz")).isFalse();
	}
}
