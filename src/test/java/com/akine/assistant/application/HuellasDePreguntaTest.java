package com.akine.assistant.application;

import com.akine.assistant.domain.port.FormasDePregunta;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class HuellasDePreguntaTest {

	private record Fila(String huella, boolean conHistorial, String herramientas) {
	}

	private final List<Fila> filas = new ArrayList<>();
	private final FormasDePregunta formas = (org, sede, huella, conHistorial, herramientas, ahora) ->
			filas.add(new Fila(huella, conHistorial, herramientas));
	private static final Executor EN_EL_MISMO_HILO = Runnable::run;

	private HuellasDePregunta contador(String clave) {
		return new HuellasDePregunta(formas, clave, EN_EL_MISMO_HILO);
	}

	@Test
	void nombres_distintos_dan_la_misma_huella() {
		HuellasDePregunta contador = contador("clave-sintetica");

		contador.contar(7, 3, "¿vino Juan Perez?", false, List.of("turnos", "buscar_persona", "turnos"));
		contador.contar(7, 3, "¿vino ana torres?", false, List.of("buscar_persona", "turnos"));
		contador.contar(7, 3, "Julio Domingo vino", false, List.of());

		assertThat(filas.get(0)).isEqualTo(filas.get(1));
		assertThat(filas.get(0).herramientas()).isEqualTo("buscar_persona,turnos");
		assertThat(filas.get(0).huella()).hasSize(32);
		assertThat(filas.get(2).huella()).isNotEqualTo(filas.get(0).huella());
		assertThat(FormaDePregunta.de("Julio Domingo vino", false).texto()).isEqualTo("P vino");
	}

	@Test
	void solo_sobreviven_las_palabras_del_dominio() {
		assertThat(FormaDePregunta.de("¿Cuánto debe María de los Ángeles Ñandú, DNI 30.123.456?", false).texto())
				.isEqualTo("cuanto debe P de los P dni N N N");
		assertThat(FormaDePregunta.de("¿?", false).texto()).isEmpty();
	}

	@Test
	void sin_clave_no_se_escribe_nada() {
		contador("").contar(7, 3, "¿vino Juan Perez?", false, List.of("turnos"));
		contador("  ").contar(7, 3, "¿vino Juan Perez?", false, List.of("turnos"));
		contador(null).contar(7, 3, "¿vino Juan Perez?", false, List.of("turnos"));

		assertThat(filas).isEmpty();
	}

	@Test
	void una_repregunta_y_el_mismo_texto_en_frio_son_formas_distintas() {
		assertThat(FormaDePregunta.de("¿y ella?", true)).isNotEqualTo(FormaDePregunta.de("¿y ella?", false));

		contador("clave-sintetica").contar(7, 3, "¿y ella?", true, List.of());
		contador("clave-sintetica").contar(7, 3, "¿y ella?", false, List.of());

		assertThat(filas.get(0)).isNotEqualTo(filas.get(1));
	}

	@Test
	void ni_un_fallo_de_la_base_ni_la_cola_llena_llegan_a_la_consulta() throws InterruptedException {
		FormasDePregunta rota = (org, sede, huella, conHistorial, herramientas, ahora) -> {
			throw new IllegalStateException("base caida");
		};
		Executor llena = tarea -> {
			throw new java.util.concurrent.RejectedExecutionException();
		};

		assertThatCode(() -> {
			new HuellasDePregunta(rota, "clave", EN_EL_MISMO_HILO).contar(7, 3, "turnos de hoy", false, List.of());
			new HuellasDePregunta(formas, "clave", llena).contar(7, 3, "turnos de hoy", false, List.of());
		}).doesNotThrowAnyException();
	}

	@Test
	void la_escritura_no_corre_en_el_hilo_de_la_consulta() throws InterruptedException {
		var soltar = new java.util.concurrent.CountDownLatch(1);
		var hilos = new java.util.concurrent.ConcurrentLinkedQueue<Thread>();
		FormasDePregunta lenta = (org, sede, huella, conHistorial, herramientas, ahora) -> {
			try {
				soltar.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			hilos.add(Thread.currentThread());
		};
		HuellasDePregunta contador = new HuellasDePregunta(lenta, "clave");

		contador.contar(7, 3, "turnos de hoy", false, List.of());
		assertThat(hilos).isEmpty();
		soltar.countDown();
		contador.destroy();

		assertThat(hilos).singleElement().isNotEqualTo(Thread.currentThread());
	}
}
