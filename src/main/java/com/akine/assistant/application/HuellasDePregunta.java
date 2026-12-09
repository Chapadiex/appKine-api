package com.akine.assistant.application;

import com.akine.assistant.domain.port.FormasDePregunta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Cuenta cuanto se repiten las preguntas sin guardar ninguna: se normaliza a una forma y solo se
 * persiste su HMAC con la clave del despliegue ({@code akine.asistente.huellas.clave}).
 *
 * <p>Sin clave no cuenta nada. Es telemetria: nada de lo que pase aca puede hacer fallar la consulta ni
 * demorarla. Se escribe en un hilo aparte (uno solo, con cola acotada: ocupa a lo sumo una conexion
 * del pool); con la cola llena o al apagar, la cuenta se pierde y se loguea.
 */
@Service
public class HuellasDePregunta implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(HuellasDePregunta.class);
	private static final String ALGORITMO = "HmacSHA256";
	private static final int BYTES_DE_HUELLA = 16;

	private static final int EN_ESPERA = 200;

	private final FormasDePregunta formas;
	private final SecretKeySpec clave;
	private final Executor ejecutor;

	@Autowired
	public HuellasDePregunta(FormasDePregunta formas, @Value("${akine.asistente.huellas.clave:}") String clave) {
		this(formas, clave, unSoloHilo());
	}

	HuellasDePregunta(FormasDePregunta formas, String clave, Executor ejecutor) {
		this.formas = formas;
		this.ejecutor = ejecutor;
		this.clave = clave == null || clave.isBlank() ? null
				: new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8), ALGORITMO);
	}

	private static ExecutorService unSoloHilo() {
		ThreadPoolExecutor hilo = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(EN_ESPERA),
				Thread.ofPlatform().name("huellas-de-pregunta").daemon().factory());
		hilo.allowCoreThreadTimeOut(true);
		return hilo;
	}

	/** @param herramientas las que uso la consulta; se guardan sin repetir y ordenadas */
	public void contar(long organizationId, long consultorioId, String pregunta, boolean conHistorial,
			Collection<String> herramientas) {
		if (clave == null) {
			return;
		}
		List<String> usadas = List.copyOf(herramientas);
		Instant ahora = Instant.now();
		try {
			ejecutor.execute(() -> sumar(organizationId, consultorioId, pregunta, conHistorial, usadas, ahora));
		}
		catch (RejectedExecutionException e) {
			log.warn("No se pudo contar la forma de la pregunta: cola llena o apagando");
		}
	}

	private void sumar(long organizationId, long consultorioId, String pregunta, boolean conHistorial,
			List<String> herramientas, Instant ahora) {
		try {
			FormaDePregunta forma = FormaDePregunta.de(pregunta, conHistorial);
			if (forma.texto().isEmpty()) {
				return;
			}
			String usadas = herramientas.isEmpty() ? "ninguna" : String.join(",", new TreeSet<>(herramientas));
			formas.sumar(organizationId, consultorioId, huella(forma.texto()), forma.conHistorial(), usadas, ahora);
		}
		catch (RuntimeException e) {
			// Solo la clase: el mensaje de un error de base puede citar valores.
			log.warn("No se pudo contar la forma de la pregunta: {}", e.getClass().getSimpleName());
		}
	}

	/** Deja escribir lo encolado antes de que se cierre el pool de conexiones. */
	@Override
	public void destroy() throws InterruptedException {
		if (ejecutor instanceof ExecutorService hilo) {
			hilo.shutdown();
			hilo.awaitTermination(5, TimeUnit.SECONDS);
		}
	}

	String huella(String forma) {
		try {
			Mac mac = Mac.getInstance(ALGORITMO);
			mac.init(clave);
			byte[] completa = mac.doFinal(forma.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(Arrays.copyOf(completa, BYTES_DE_HUELLA));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("No se pudo calcular la huella", e);
		}
	}
}
