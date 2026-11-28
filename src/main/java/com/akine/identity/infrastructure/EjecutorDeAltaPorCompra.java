package com.akine.identity.infrastructure;

import com.akine.identity.application.LanzadorDeAltaPorCompra;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Ejecutor acotado del alta por compra directa (28/11/2026, tramo B §9.10).
 *
 * <p>La aplicacion no tenia ningun ejecutor asincronico (no hay {@code @EnableAsync}); este es el
 * minimo: <b>2 hilos fijos y una cola de 50</b>. Cada alta usa una conexion del pool durante su
 * transaccion, asi que mas hilos competirian con los pedidos de la API por el pool de Hikari; dos
 * alcanzan para el ritmo de compras de un SaaS chico. Con la cola llena el alta se descarta con un
 * WARN: la compra queda PROVISIONANDO y la relanzan la consulta publica (a los 2 minutos) o la
 * plataforma desde la bandeja (a los 5 se cuenta a revisar).
 *
 * <p>Al apagar espera hasta 30 s que terminen las altas en curso; una que se corte a mitad se
 * deshace entera (es una sola transaccion) y vuelve a quedar para relanzar.
 */
@Component
public class EjecutorDeAltaPorCompra implements LanzadorDeAltaPorCompra, DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(EjecutorDeAltaPorCompra.class);

	private final ThreadPoolTaskExecutor ejecutor;

	public EjecutorDeAltaPorCompra() {
		ejecutor = new ThreadPoolTaskExecutor();
		ejecutor.setCorePoolSize(2);
		ejecutor.setMaxPoolSize(2);
		ejecutor.setQueueCapacity(50);
		ejecutor.setThreadNamePrefix("alta-compra-");
		ejecutor.setWaitForTasksToCompleteOnShutdown(true);
		ejecutor.setAwaitTerminationSeconds(30);
		ejecutor.initialize();
	}

	@Override
	public void lanzar(Runnable alta) {
		try {
			ejecutor.execute(alta);
		} catch (TaskRejectedException llena) {
			log.warn("Cola del alta por compra llena: la compra queda PROVISIONANDO y se relanza despues");
		}
	}

	@Override
	public void destroy() {
		ejecutor.shutdown();
	}
}
