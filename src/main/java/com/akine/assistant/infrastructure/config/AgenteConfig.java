package com.akine.assistant.infrastructure.config;

import com.akine.assistant.application.AgenteDelAsistente;
import com.akine.assistant.application.AuditoriaDelAsistente;
import com.akine.assistant.application.CatalogoDeHerramientas;
import com.akine.assistant.application.ProveedoresPorCentro;
import com.akine.assistant.application.ProveedoresSegunElPlan;
import com.akine.organization.spi.IaDelCentro;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.assistant.spi.HerramientaDelAgente;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Cableado del agente del asistente (docs/diseno/AKINE-asistente-agente.md §5.2).
 *
 * <p>Desde la IA por plan (docs/diseno/AKINE-ia-con-key-propia.md) el despliegue ya no elige el proveedor del
 * asistente: lo define el plan de cada centro ({@link IaDelCentro}) y no hay respaldo a otro modelo.
 */
@Configuration
public class AgenteConfig {

	static final String PROMPT = "asistente/prompt-agente.txt";

	@Bean
	public CatalogoDeHerramientas catalogoDeHerramientasDelAgente(ObjectProvider<HerramientaDelAgente> herramientas,
			@Value("${akine.asistente.agente.herramientas-ocultas:}") List<String> ocultas) {
		return new CatalogoDeHerramientas(herramientas.orderedStream().toList(),
				ocultas.stream().map(String::strip).filter(o -> !o.isEmpty()).toList());
	}

	/**
	 * El proveedor de cada centro segun su plan: Claude con la clave que le corresponde, sin respaldo
	 * (docs/diseno/AKINE-ia-con-key-propia.md).
	 */
	@Bean
	public ProveedoresPorCentro proveedoresPorCentro(IaDelCentro ia, FabricaDeClaude claude) {
		return new ProveedoresSegunElPlan(ia, claude);
	}

	@Bean
	public AgenteDelAsistente agenteDelAsistente(ProveedoresPorCentro proveedores, CatalogoDeHerramientas catalogo,
			AuditoriaDelAsistente auditoria,
			@Value("${akine.asistente.agente.max-vueltas:8}") int maxVueltas,
			@Value("${akine.asistente.agente.plazo-total-segundos:30}") int plazoTotalSegundos) {
		return new AgenteDelAsistente(proveedores, catalogo, auditoria, AsistenteConfig.leerPrompt(PROMPT), maxVueltas,
				Duration.ofSeconds(plazoTotalSegundos), Clock.systemUTC());
	}
}
