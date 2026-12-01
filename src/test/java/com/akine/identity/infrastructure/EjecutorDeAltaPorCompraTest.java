package com.akine.identity.infrastructure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import javax.sql.DataSource;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** El ejecutor acotado del alta por compra directa (tramo B §9.10). */
class EjecutorDeAltaPorCompraTest {

	@Test
	@DisplayName("Corre el alta en uno de sus hilos y al apagarse espera")
	void corre_y_se_apaga() throws Exception {
		EjecutorDeAltaPorCompra ejecutor = new EjecutorDeAltaPorCompra(mock(DataSource.class));
		CountDownLatch corrio = new CountDownLatch(1);
		String[] hilo = new String[1];

		ejecutor.lanzar(() -> {
			hilo[0] = Thread.currentThread().getName();
			corrio.countDown();
		});

		assertThat(corrio.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(hilo[0]).startsWith("alta-compra-");
		ejecutor.destroy();
	}

	@Test
	@DisplayName("Con la cola llena descarta el alta sin propagar: la compra queda para relanzar")
	void cola_llena() {
		ThreadPoolTaskExecutor lleno = mock(ThreadPoolTaskExecutor.class);
		willThrow(new TaskRejectedException("llena")).given(lleno).execute(any(Runnable.class));
		EjecutorDeAltaPorCompra ejecutor = new EjecutorDeAltaPorCompra(lleno);

		assertThatCode(() -> ejecutor.lanzar(() -> { })).doesNotThrowAnyException();

		ejecutor.destroy();
		verify(lleno).shutdown();
	}
}
