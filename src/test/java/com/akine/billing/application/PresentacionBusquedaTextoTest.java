package com.akine.billing.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PresentacionBusquedaTextoTest {

	@Test
	@DisplayName("'N.º 12', 'Nº 12', 'Nro 12', 'lote 12', '#12' y '12' son el lote 12")
	void numero_de_lote() {
		for (String q : new String[] {"N.º 12", "nº 12", "N° 12", "Nro. 12", "nro 12", "lote 12", "Lote N.º 12", "#12", " 12 ", "12"}) {
			assertThat(PresentacionService.numeroDelLote(q)).as(q).isEqualTo(12);
		}
		assertThat(PresentacionService.numeroDelLote("N.º")).isNull();
		assertThat(PresentacionService.numeroDelLote("OSDE 12")).isNull();
		assertThat(PresentacionService.numeroDelLote(null)).isNull();
	}

	@Test
	@DisplayName("'Sin número' y 'borrador' encuentran los borradores")
	void sin_numero_es_borrador() {
		assertThat(PresentacionService.codigosDeEstadoPorEtiqueta("SIN NUMERO")).isEqualTo("BORRADOR");
		assertThat(PresentacionService.codigosDeEstadoPorEtiqueta("sin número (borrador)")).isEqualTo("BORRADOR");
		assertThat(PresentacionService.codigosDeEstadoPorEtiqueta("borrador")).isEqualTo("BORRADOR");
		assertThat(PresentacionService.codigosDeEstadoPorEtiqueta("anulada")).isEqualTo("ANULADA");
	}
}
