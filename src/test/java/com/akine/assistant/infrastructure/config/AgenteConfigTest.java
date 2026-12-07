package com.akine.assistant.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El bloque de conocimiento del system ({@code akine.asistente.prompt.conocimiento}). */
class AgenteConfigTest {

	private final String system = AsistenteConfig.leerPrompt(AgenteConfig.PROMPT);

	@Test
	void sinRutaElSystemNoCambia() {
		assertThat(AgenteConfig.conConocimiento(system, "")).isSameAs(system);
		assertThat(AgenteConfig.conConocimiento(system, null)).isSameAs(system);
	}

	@Test
	void elBloqueVaAlFinalYSinSusComentarios() {
		String con = AgenteConfig.conConocimiento(system, "classpath:asistente/conocimiento-ejemplo.txt");

		assertThat(con).startsWith(system).contains("Conocimiento del centro:").doesNotContain("EJEMPLO", "<!--");
	}

	@Test
	void leeUnArchivoDeDiscoYUnoQueFaltaImpideArrancar(@TempDir Path dir) throws IOException {
		Path archivo = Files.writeString(dir.resolve("conocimiento.txt"), "uno\r\ndos\r\n");

		assertThat(AgenteConfig.conConocimiento("s\n", archivo.toString())).isEqualTo("s\n\nuno\ndos\n");
		assertThatThrownBy(() -> AgenteConfig.conConocimiento("s", dir.resolve("no-esta.txt").toString()))
				.hasMessageContaining("no-esta.txt");
	}
}
