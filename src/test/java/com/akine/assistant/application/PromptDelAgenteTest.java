package com.akine.assistant.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Lo que el prompt le enseña a escribir tiene que salir bien una vez renderizado. */
class PromptDelAgenteTest {

	@Test
	void la_frase_de_vigencia_del_prompt_se_lee_bien() throws IOException {
		String frase = "vigente {{r1.vigencia}}";
		try (var entrada = getClass().getResourceAsStream("/asistente/prompt-agente.txt")) {
			assertThat(new String(entrada.readAllBytes(), StandardCharsets.UTF_8))
					.contains("\"" + frase + "\"").doesNotContain("al {{r1.vigencia}}");
		}
		var verificador = new VerificadorDeRespuesta();
		verificador.agregarContexto(null, LocalDate.of(2026, 12, 7));
		verificador.registrar(List.of(Map.of("practica", "TENS")), 1, null,
				List.of("Datos vigentes al 2026-12-07."), null, Map.of());

		assertThat(verificador.verificar(frase).texto()).isEqualTo("vigente el 07/12");
	}
}
