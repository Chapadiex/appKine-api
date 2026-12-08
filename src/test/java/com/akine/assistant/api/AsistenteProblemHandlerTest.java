package com.akine.assistant.api;

import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException.Motivo;
import com.akine.assistant.domain.exception.ModeloNoDisponibleException;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

class AsistenteProblemHandlerTest {

	private final AsistenteProblemHandler handler = new AsistenteProblemHandler();

	/** Sea cual sea el motivo, el usuario del centro lee lo mismo: no se entera de si falta la clave o el credito. */
	@Test
	void sin_servicio_es_503_asistente_sin_servicio_con_el_mismo_mensaje_para_todos_los_motivos() {
		for (Motivo motivo : Motivo.values()) {
			ProblemDetail problema = handler.handleSinServicio(new AsistenteSinServicioException(motivo));

			assertThat(problema.getStatus()).isEqualTo(503);
			assertThat(problema.getType().toString()).isEqualTo("https://akine.app/problems/asistente-sin-servicio");
			assertThat(problema.getDetail())
					.isEqualTo("El asistente no está disponible en este momento. Avisale a quien administra el centro.")
					.doesNotContain(motivo.name());
		}
	}

	@Test
	void el_modelo_no_disponible_a_secas_sigue_siendo_asistente_no_disponible() {
		ProblemDetail problema = handler.handleModeloNoDisponible(new ModeloNoDisponibleException());

		assertThat(problema.getStatus()).isEqualTo(503);
		assertThat(problema.getType().toString()).endsWith("/asistente-no-disponible");
	}
}
