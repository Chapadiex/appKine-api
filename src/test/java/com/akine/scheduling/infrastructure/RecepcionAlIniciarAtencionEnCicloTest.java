package com.akine.scheduling.infrastructure;

import com.akine.scheduling.application.PrepagoView;
import com.akine.scheduling.spi.RecepcionAlIniciarAtencion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Cuando el inicio de la atencion avisa un cobro previo pendiente (contrato 0.240.0). */
class RecepcionAlIniciarAtencionEnCicloTest {

	@Test
	@DisplayName("prepago PENDIENTE: un aviso FALTA_COBRAR_PREPAGO con importe, moneda y concepto")
	void pendiente_avisa() {
		PrepagoView pendiente = new PrepagoView(PrepagoView.PENDIENTE, new BigDecimal("1500.00"), "ARS",
				null, null, null, PrepagoView.COSEGURO, true);

		var avisos = RecepcionAlIniciarAtencionEnCiclo.avisosDe(Optional.of(pendiente));

		assertThat(avisos).singleElement().satisfies(aviso -> {
			assertThat(aviso.codigo()).isEqualTo(RecepcionAlIniciarAtencion.FALTA_COBRAR_PREPAGO);
			assertThat(aviso.importe()).isEqualByComparingTo("1500.00");
			assertThat(aviso.moneda()).isEqualTo("ARS");
			assertThat(aviso.concepto()).isEqualTo(PrepagoView.COSEGURO);
			assertThat(aviso.mensaje()).contains("coseguro").contains("1500.00 ARS");
		});
	}

	@Test
	@DisplayName("NO_EXIGIDO (cobro previo apagado o nada que cobrar) y REGISTRADO: sin avisos")
	void sin_pendiente_no_avisa() {
		PrepagoView informativo = new PrepagoView(PrepagoView.NO_EXIGIDO, new BigDecimal("1500.00"), "ARS",
				null, null, null, PrepagoView.COSEGURO, false);
		PrepagoView registrado = new PrepagoView(PrepagoView.REGISTRADO, null, "ARS", 9L,
				new BigDecimal("1500.00"), BigDecimal.ZERO);

		assertThat(RecepcionAlIniciarAtencionEnCiclo.avisosDe(Optional.of(informativo))).isEmpty();
		assertThat(RecepcionAlIniciarAtencionEnCiclo.avisosDe(Optional.of(registrado))).isEmpty();
		assertThat(RecepcionAlIniciarAtencionEnCiclo.avisosDe(Optional.empty())).isEmpty();
	}
}
