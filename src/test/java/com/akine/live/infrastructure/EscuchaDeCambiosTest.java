package com.akine.live.infrastructure;

import com.akine.live.application.CambiosEnVivo.Cambio;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EscuchaDeCambiosTest {

	private final JsonMapper json = JsonMapper.builder().build();

	@Test
	void lee_el_aviso_de_la_base() {
		Cambio c = EscuchaDeCambios.leer(json.readTree(
				"{\"o\":1,\"s\":3,\"t\":\"turnos\",\"op\":\"alta\",\"ids\":[7,8],\"p\":[4],\"n\":2,\"c\":9}"));

		assertThat(c).isEqualTo(new Cambio(1, 3, "turnos", "alta", java.util.List.of(7L, 8L), 9L, java.util.List.of(4L)));
	}

	@Test
	void sin_cuenta_ni_ids_tambien_sirve() {
		Cambio c = EscuchaDeCambios.leer(json.readTree("{\"o\":1,\"s\":3,\"t\":\"caja\",\"op\":\"cambio\",\"ids\":[],\"c\":null}"));

		assertThat(c.cuentaId()).isNull();
		assertThat(c.ids()).isEmpty();
	}

	@Test
	void un_aviso_sin_sede_se_rechaza() {
		assertThatThrownBy(() -> EscuchaDeCambios.leer(json.readTree("{\"o\":1}")))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
