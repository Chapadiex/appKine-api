package com.akine;

import com.akine.assistant.api.AsistenteProblemHandler;
import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.encounter.api.EncounterProblemHandler;
import com.akine.encounter.domain.exception.ModeloDeEvolucionNoDisponibleException;
import com.akine.knowledge.api.KnowledgeProblemHandler;
import com.akine.knowledge.domain.exception.AsistenteNoDisponibleException;
import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import com.akine.platform.spi.modelo.ModeloSinServicioException.Motivo;
import com.akine.platform.spi.problem.ProblemType;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las tres funciones que usan el modelo del centro (biblioteca, sugerencias de evolucion y dictado) responden
 * el mismo 503 {@code asistente-sin-servicio}, con el mismo mensaje generico, sin importar el motivo; una
 * caida del modelo sigue siendo el problema propio de cada funcion.
 */
class SinServicioDeIaEnLasFuncionesTest {

	private static final ModeloSinServicioException SIN_IA = new ModeloSinServicioException(Motivo.SIN_IA);
	private static final ModeloSinServicioException SIN_CREDENCIAL = new ModeloSinServicioException(Motivo.SIN_CREDENCIAL);

	@Test
	void la_biblioteca_responde_sin_servicio_y_no_confunde_una_caida_del_modelo() {
		KnowledgeProblemHandler handler = new KnowledgeProblemHandler();

		for (ModeloSinServicioException motivo : new ModeloSinServicioException[] {SIN_IA, SIN_CREDENCIAL}) {
			ProblemDetail sinServicio = handler.handleAsistenteNoDisponible(new AsistenteNoDisponibleException(motivo));
			assertThat(sinServicio.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
			assertThat(sinServicio.getType()).isEqualTo(ProblemType.ASISTENTE_SIN_SERVICIO.uri());
			assertThat(sinServicio.getDetail()).isEqualTo(ModeloSinServicioException.MENSAJE_AL_USUARIO);
		}
		ProblemDetail caida = handler.handleAsistenteNoDisponible(
				new AsistenteNoDisponibleException(new ModeloNoDisponibleException()));
		assertThat(caida.getType()).isEqualTo(ProblemType.ASISTENTE_NO_DISPONIBLE.uri());
	}

	@Test
	void las_sugerencias_responden_sin_servicio_y_una_caida_sigue_siendo_modelo_no_disponible() {
		EncounterProblemHandler handler = new EncounterProblemHandler();

		ProblemDetail sinServicio = handler.handleModeloNoDisponible(new ModeloDeEvolucionNoDisponibleException(SIN_IA));
		assertThat(sinServicio.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(sinServicio.getType()).isEqualTo(ProblemType.ASISTENTE_SIN_SERVICIO.uri());
		assertThat(sinServicio.getDetail()).isEqualTo(ModeloSinServicioException.MENSAJE_AL_USUARIO);

		ProblemDetail caida = handler.handleModeloNoDisponible(
				new ModeloDeEvolucionNoDisponibleException(new ModeloNoDisponibleException()));
		assertThat(caida.getType()).isEqualTo(ProblemType.MODELO_NO_DISPONIBLE.uri());
	}

	@Test
	void el_dictado_responde_sin_servicio_y_una_caida_sigue_siendo_dictado_no_disponible() {
		AsistenteProblemHandler handler = new AsistenteProblemHandler();

		ProblemDetail sinServicio = handler.handleDictadoNoDisponible(new DictadoNoDisponibleException(SIN_CREDENCIAL));
		assertThat(sinServicio.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(sinServicio.getType()).isEqualTo(ProblemType.ASISTENTE_SIN_SERVICIO.uri());
		assertThat(sinServicio.getDetail()).isEqualTo(ModeloSinServicioException.MENSAJE_AL_USUARIO);

		ProblemDetail caida = handler.handleDictadoNoDisponible(
				new DictadoNoDisponibleException(new ModeloNoDisponibleException()));
		assertThat(caida.getType()).isEqualTo(ProblemType.DICTADO_NO_DISPONIBLE.uri());
	}

	private static final ModeloSinServicioException SIN_CUPO = new ModeloSinServicioException(Motivo.CUPO_AGOTADO);

	private static void esCupoAgotado(ProblemDetail problema) {
		assertThat(problema.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(problema.getType()).isEqualTo(ProblemType.IA_CUPO_AGOTADO.uri());
		assertThat(problema.getDetail()).isEqualTo(ModeloSinServicioException.MENSAJE_CUPO_AGOTADO);
	}

	@Test
	void la_biblioteca_con_el_cupo_agotado_responde_ia_cupo_agotado() {
		esCupoAgotado(new KnowledgeProblemHandler()
				.handleAsistenteNoDisponible(new AsistenteNoDisponibleException(SIN_CUPO)));
	}

	@Test
	void las_sugerencias_con_el_cupo_agotado_responden_ia_cupo_agotado() {
		esCupoAgotado(new EncounterProblemHandler()
				.handleModeloNoDisponible(new ModeloDeEvolucionNoDisponibleException(SIN_CUPO)));
	}

	@Test
	void el_dictado_con_el_cupo_agotado_responde_ia_cupo_agotado() {
		var repartidor = new com.akine.assistant.application.RepartidorDeEvaluacion(organizacion -> {
			throw SIN_CUPO;
		}, "prompt", java.time.Duration.ofSeconds(1));

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> repartidor.repartir(7L, "dolor 5"))
				.isInstanceOfSatisfying(DictadoNoDisponibleException.class,
						e -> esCupoAgotado(new AsistenteProblemHandler().handleDictadoNoDisponible(e)));
	}
}
