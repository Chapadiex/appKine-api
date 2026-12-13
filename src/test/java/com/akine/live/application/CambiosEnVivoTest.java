package com.akine.live.application;

import com.akine.live.application.CambiosEnVivo.Cambio;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CambiosEnVivoTest {

	private final CambiosEnVivo cambios = new CambiosEnVivo();

	private static Cambio de(long sede, String tema) {
		return new Cambio(1, sede, tema, "alta", List.of(5L), 9L, List.of());
	}

	@Test
	void entrega_solo_a_la_sede_y_los_temas_suscriptos() {
		List<Cambio> turnos = new ArrayList<>();
		List<Cambio> caja = new ArrayList<>();
		cambios.suscribir(1, 3, Set.of(CambiosEnVivo.TURNOS), turnos::add);
		cambios.suscribir(1, 3, Set.of(CambiosEnVivo.CAJA), caja::add);

		cambios.publicar(de(3, CambiosEnVivo.TURNOS));
		cambios.publicar(de(4, CambiosEnVivo.TURNOS));
		cambios.publicar(new Cambio(2, 3, CambiosEnVivo.TURNOS, "alta", List.of(), null, List.of()));

		assertThat(turnos).hasSize(1);
		assertThat(caja).isEmpty();
	}

	@Test
	void cerrar_saca_del_reparto_y_un_destino_que_falla_no_corta_a_los_demas() {
		List<Cambio> sano = new ArrayList<>();
		cambios.suscribir(1, 3, Set.of(CambiosEnVivo.TURNOS), c -> {
			throw new IllegalStateException("cliente ido");
		});
		var cerrada = cambios.suscribir(1, 3, Set.of(CambiosEnVivo.TURNOS), c -> sano.add(c));
		cambios.suscribir(1, 3, Set.of(CambiosEnVivo.TURNOS), sano::add);

		cambios.publicar(de(3, CambiosEnVivo.TURNOS));
		assertThat(sano).hasSize(2);
		assertThat(cambios.suscriptas()).as("el que fallo se saco solo").isEqualTo(2);

		cerrada.close();
		cambios.publicar(de(3, CambiosEnVivo.TURNOS));
		assertThat(sano).hasSize(3);
		assertThat(cambios.suscriptas()).isEqualTo(1);
	}
}
