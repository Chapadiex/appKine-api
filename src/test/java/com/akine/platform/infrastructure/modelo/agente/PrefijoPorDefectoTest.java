package com.akine.platform.infrastructure.modelo.agente;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.platform.spi.modelo.agente.DefinicionDeHerramienta;
import com.akine.platform.spi.modelo.agente.MensajeDelAgente;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import com.anthropic.core.ObjectMappers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Con las banderas de costo apagadas, el pedido a Claude es byte por byte el de {@code 6b584d2c}:
 * agregarlas no movio el serializador. La referencia se genero con ese codigo.
 *
 * <p><b>No fija los valores por defecto del {@code application.yml}</b>: los arma a mano, aca abajo.
 * El default del esfuerzo es {@code low} y el del bloque de conocimiento es el recurso del classpath,
 * las dos cosas por medicion; cambiarlos no hace fallar esta prueba.
 */
class PrefijoPorDefectoTest {

	private static final String ESQUEMA = """
			{"type":"object","properties":{"fecha":{"type":"string"}},"required":["fecha"],\
			"additionalProperties":false}""";

	@Test
	void elCuerpoDelPedidoNoCambia() throws Exception {
		var properties = new AgenteProperties("claude", "", "medium", 8, 30,
				new AgenteProperties.Claude("", "claude-sonnet-5-5", 16000), null);
		var pedido = new PedidoAlAgente("Sos el asistente.",
				List.of(new DefinicionDeHerramienta("turnos", "Turnos", ESQUEMA),
						new DefinicionDeHerramienta("caja", "Caja", ESQUEMA),
						new DefinicionDeHerramienta("reporte", "Reporte", ESQUEMA, true)),
				List.of(new MensajeDelAgente.DelUsuario("Turnos de hoy?")), Duration.ofSeconds(5));

		String cuerpo = ObjectMappers.jsonMapper()
				.writeValueAsString(new ClaudeProveedor(properties, null).parametros(pedido)._body());

		try (var referencia = getClass().getResourceAsStream("/asistente/pedido-por-defecto.json")) {
			assertThat(cuerpo).isEqualTo(new String(referencia.readAllBytes(), StandardCharsets.UTF_8));
		}
	}
}
