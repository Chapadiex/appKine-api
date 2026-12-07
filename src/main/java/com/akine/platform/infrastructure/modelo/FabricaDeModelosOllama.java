package com.akine.platform.infrastructure.modelo;

import com.akine.platform.spi.modelo.ConfiguracionDeModelo;
import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.ModeloDeLenguaje;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Arma {@link OllamaModeloDeLenguaje} o {@link ModeloDeLenguajeDePrueba}, con cupo si se pide. */
@Component
public class FabricaDeModelosOllama implements FabricaDeModelos {

	private Environment entorno;

	@Autowired(required = false)
	public void configurar(Environment entorno) { this.entorno = entorno; }

	@Override
	public ModeloDeLenguaje crear(ConfiguracionDeModelo configuracion) {
		return crear(configuracion, "general");
	}

	@Override
	public ModeloDeLenguaje crear(ConfiguracionDeModelo configuracion, String funcion) {
		ModeloDeLenguaje modelo = switch (configuracion.tipo()) {
			case ConfiguracionDeModelo.OLLAMA -> ollama(configuracion, funcion);
			case ConfiguracionDeModelo.PRUEBA -> new ModeloDeLenguajeDePrueba(configuracion.jsonDePrueba());
			default -> throw new IllegalArgumentException(
					"Tipo de modelo desconocido: '" + configuracion.tipo() + "' (ollama o prueba)");
		};
		return configuracion.concurrencia() > 0 ? new ModeloConCupo(modelo, configuracion.concurrencia()) : modelo;
	}

	@Override
	public CompletableFuture<Integer> precargar(ConfiguracionDeModelo configuracion, Duration plazo) {
		if (ConfiguracionDeModelo.PRUEBA.equals(configuracion.tipo())) {
			return CompletableFuture.completedFuture(200);
		}
		return ollama(configuracion, "biblioteca").precargar(plazo);
	}

	private OllamaModeloDeLenguaje ollama(ConfiguracionDeModelo configuracion, String funcion) {
		int contexto = entorno == null ? 16384 : entorno.getProperty("akine.modelos.ollama.num-ctx", Integer.class, 16384);
		String global = entorno == null ? "auto" : entorno.getProperty("akine.modelos.ollama.think", "auto");
		String think = entorno == null ? global : entorno.getProperty("akine.modelos.ollama." + funcion + ".think", global);
		return new OllamaModeloDeLenguaje(configuracion.url(), configuracion.nombre(), configuracion.keepAlive(), contexto, think);
	}
}
