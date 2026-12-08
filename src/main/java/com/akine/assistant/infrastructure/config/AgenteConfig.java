package com.akine.assistant.infrastructure.config;

import com.akine.assistant.application.AgenteDelAsistente;
import com.akine.assistant.application.AuditoriaDelAsistente;
import com.akine.assistant.application.CatalogoDeHerramientas;
import com.akine.assistant.application.ProveedoresDelAgente;
import com.akine.assistant.application.ProveedoresElegidosPorCentro;
import com.akine.assistant.application.ProveedoresPorCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.util.ResourceUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Cableado del agente del asistente (docs/diseno/AKINE-asistente-agente.md §5.2).
 *
 * <p>{@code akine.asistente.agente.proveedor} elige el principal y {@code .alternativo} el que se usa
 * si el principal no responde, entre los beans de {@link ProveedorDeAgente} por su {@code nombre()}.
 * Los proveedores los registra {@code platform}; este modulo no conoce su implementacion. Un nombre
 * sin bean no impide arrancar (el asistente puede estar apagado, o sin key): la consulta responde 503.
 */
@Configuration
public class AgenteConfig {

	private static final Logger log = LoggerFactory.getLogger(AgenteConfig.class);

	static final String PROMPT = "asistente/prompt-agente.txt";

	@Bean
	public CatalogoDeHerramientas catalogoDeHerramientasDelAgente(ObjectProvider<HerramientaDelAgente> herramientas,
			@Value("${akine.asistente.agente.herramientas-ocultas:}") List<String> ocultas) {
		return new CatalogoDeHerramientas(herramientas.orderedStream().toList(),
				ocultas.stream().map(String::strip).filter(o -> !o.isEmpty()).toList());
	}

	@Bean
	public ProveedoresDelAgente proveedoresDelAgente(ObjectProvider<ProveedorDeAgente> proveedores,
			@Value("${akine.asistente.agente.proveedor:claude}") String principal,
			@Value("${akine.asistente.agente.alternativo:}") String alternativo) {
		List<ProveedorDeAgente> disponibles = proveedores.orderedStream().toList();
		ProveedorDeAgente elegido = buscar(disponibles, principal);
		ProveedorDeAgente respaldo = alternativo == null || alternativo.isBlank() || alternativo.equals(principal)
				? null : buscar(disponibles, alternativo);
		avisarSiNoExiste("proveedor", principal, elegido, disponibles);
		if (respaldo == null && alternativo != null && !alternativo.equals(principal)) {
			avisarSiNoExiste("alternativo", alternativo, null, disponibles);
		}
		if (elegido == null) {
			log.info("No hay proveedor del agente '{}'; alternativo: {}", principal,
					respaldo == null ? "ninguno" : respaldo.nombre());
		}
		return new ProveedoresDelAgente(elegido, respaldo);
	}

	/**
	 * Un nombre mal escrito no impide arrancar, pero tampoco puede pasar callado: con proveedores
	 * registrados y ninguno con ese nombre, WARN con los que hay. Sin ninguno (asistente apagado) no
	 * hay nada que avisar.
	 */
	private static void avisarSiNoExiste(String propiedad, String nombre, ProveedorDeAgente encontrado,
			List<ProveedorDeAgente> disponibles) {
		if (encontrado != null || nombre == null || nombre.isBlank() || disponibles.isEmpty()) {
			return;
		}
		log.warn("akine.asistente.agente.{}='{}' no coincide con ningun proveedor; disponibles: {}", propiedad,
				nombre.strip(), disponibles.stream().map(ProveedorDeAgente::nombre).toList());
	}

	static ProveedorDeAgente buscar(List<ProveedorDeAgente> disponibles, String nombre) {
		if (nombre == null || nombre.isBlank()) {
			return null;
		}
		return disponibles.stream().filter(p -> nombre.strip().equals(p.nombre())).findFirst().orElse(null);
	}

	/**
	 * Los proveedores que eligio cada centro: Claude con su clave (y el servidor de alternativo) o los del
	 * servidor (docs/diseno/AKINE-asistente-clave-anthropic.md).
	 */
	@Bean
	public ProveedoresPorCentro proveedoresPorCentro(ProveedoresDelAgente delServidor, ProveedoresDeLosCentros centros,
			FabricaDeClaude claude) {
		return new ProveedoresElegidosPorCentro(delServidor, centros, claude);
	}

	@Bean
	public AgenteDelAsistente agenteDelAsistente(ProveedoresPorCentro proveedores, CatalogoDeHerramientas catalogo,
			AuditoriaDelAsistente auditoria,
			@Value("${akine.asistente.agente.max-vueltas:8}") int maxVueltas,
			@Value("${akine.asistente.agente.plazo-total-segundos:30}") int plazoTotalSegundos,
			@Value("${akine.asistente.resultado.filas-al-modelo:true}") boolean filasAlModelo,
			@Value("${akine.asistente.prompt.conocimiento:}") String conocimiento) {
		AgenteDelAsistente agente = new AgenteDelAsistente(proveedores, catalogo, auditoria,
				conConocimiento(AsistenteConfig.leerPrompt(PROMPT), conocimiento), maxVueltas,
				Duration.ofSeconds(plazoTotalSegundos), Clock.systemUTC());
		agente.filasAlModelo(filasAlModelo);
		return agente;
	}

	/**
	 * El system con el bloque de conocimiento ({@code akine.asistente.prompt.conocimiento}) al final, para
	 * no mover nada de lo que va antes. {@code ruta} es {@code classpath:...} o un archivo en disco; se lee
	 * una sola vez, al arrancar, asi el prefijo es el mismo en todas las vueltas. Los comentarios
	 * {@code <!-- -->} del archivo no viajan. Sin ruta, el system no cambia; una ruta que no se puede leer
	 * impide arrancar, para no medir sin el bloque creyendo que esta.
	 */
	static String conConocimiento(String system, String ruta) {
		if (ruta == null || ruta.isBlank()) {
			return system;
		}
		String origen = ruta.strip();
		Resource recurso = origen.startsWith(ResourceUtils.CLASSPATH_URL_PREFIX)
				? new ClassPathResource(origen.substring(ResourceUtils.CLASSPATH_URL_PREFIX.length()))
				: new FileSystemResource(origen);
		String bloque;
		try (InputStream entrada = recurso.getInputStream()) {
			bloque = new String(entrada.readAllBytes(), StandardCharsets.UTF_8)
					.replace("\r\n", "\n").replaceAll("(?s)<!--.*?-->", "").strip();
		}
		catch (IOException e) {
			throw new UncheckedIOException("No se pudo leer akine.asistente.prompt.conocimiento: " + origen, e);
		}
		if (bloque.isEmpty()) {
			log.warn("El bloque de conocimiento {} esta vacio: el system queda sin cambios", origen);
			return system;
		}
		log.info("Bloque de conocimiento del asistente: {} ({} caracteres)", origen, bloque.length());
		return system + (system.endsWith("\n") ? "\n" : "\n\n") + bloque + "\n";
	}
}
