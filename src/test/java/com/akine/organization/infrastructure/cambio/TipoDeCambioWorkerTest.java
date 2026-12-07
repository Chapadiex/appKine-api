package com.akine.organization.infrastructure.cambio;

import com.akine.organization.application.ActualizadorDeTipoDeCambio;
import com.akine.organization.application.FuenteDeTipoDeCambio.CotizacionPublicada;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import com.akine.organization.application.TipoDeCambioService.ActualizacionDeTipoDeCambio;
import com.akine.organization.domain.TipoDeCambio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** El job nunca propaga: una excepcion que escapa de un @Scheduled apaga la tarea. */
class TipoDeCambioWorkerTest {

	@Test
	@DisplayName("Actualiza como sistema (sin cuenta) y una fuente caida no escapa")
	void tick() {
		ActualizadorDeTipoDeCambio actualizador = mock(ActualizadorDeTipoDeCambio.class);
		TipoDeCambio tc = new TipoDeCambio(new BigDecimal("1645.00"), Instant.now(), null,
				TipoDeCambio.Origen.AUTOMATICO);
		CotizacionPublicada c = new CotizacionPublicada(new BigDecimal("1645"), null, "x");
		given(actualizador.actualizar(null))
				.willReturn(new ActualizacionDeTipoDeCambio(tc, true, c))
				.willReturn(new ActualizacionDeTipoDeCambio(tc, false, c))
				.willThrow(new TipoDeCambioNoDisponibleException("caida"));
		TipoDeCambioWorker worker = new TipoDeCambioWorker(actualizador);

		assertThatCode(() -> {
			worker.tick();
			worker.tick();
			worker.tick();
		}).doesNotThrowAnyException();
		verify(actualizador, times(3)).actualizar(null);
	}
}
