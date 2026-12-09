package com.akine.resource.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.resource.application.EspacioView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La busqueda de espacios (q) compara contra lo que la tabla muestra, no solo contra el nombre. */
class BusquedaDeEspaciosTest {

	private static EspacioView espacio(String estado, String motivo) {
		return new EspacioView(1L, 1L, 1L, "Box 1", "SALA_GRUPAL", 8, "Cerca de recepción",
				null, null, estado, true, null, motivo, 0L);
	}

	@Test
	@DisplayName("encuentra por nombre, notas, tipo y capacidad sin distinguir mayusculas ni acentos")
	void encuentra_por_lo_visible() {
		EspacioView activo = espacio("ACTIVO", null);

		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, "BOX")).isTrue();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, "recepcion")).isTrue();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, "sala grupal")).isTrue();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, "8 personas")).isTrue();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, "pileta")).isFalse();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(activo, null)).isTrue();
	}

	@Test
	@DisplayName("el motivo de la baja solo se busca en los espacios dados de baja")
	void motivo_de_la_baja() {
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(espacio("INACTIVO", "Humedad"), "humedad"))
				.isTrue();
		assertThat(EspacioController.coincideConLoQueMuestraLaTabla(espacio("ACTIVO", "Humedad"), "humedad"))
				.isFalse();
	}
}
