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
		assertThat(prompt()).contains("\"" + frase + "\"").doesNotContain("al {{r1.vigencia}}");
		var verificador = new VerificadorDeRespuesta();
		verificador.agregarContexto(null, LocalDate.of(2026, 12, 7));
		verificador.registrar(List.of(Map.of("practica", "TENS")), 1, null,
				List.of("Datos vigentes al 2026-12-07."), null, Map.of());

		assertThat(verificador.verificar(frase).texto()).isEqualTo("vigente el 07/12");
	}

	/** Si el prompt se recorta, estas son las reglas que sostienen la tasa de rechazo de la etapa 1. */
	@Test
	void el_prompt_conserva_las_reglas_de_marcadores() throws IOException {
		assertThat(prompt()).contains(
				"El período consultado es {{r1.periodo}}",
				"\"vigente {{r1.vigencia}}\"",
				"{{r1.total}}, {{r1.filas}} o {{r1.<campo>_distintos}}",
				"cifras de resumen se citan con la clave tal como viene",
				"puede traer sufijo: {{r1.ingresos_ars}}",
				"\"Podés verlo en {{r1.enlace}}.\"",
				"Nunca escribas a mano", "fechas", "cantidades ni montos");
	}

	/** De una herramienta diferida el modelo no ve la definición: sin su línea en el índice no sabe que existe. */
	@Test
	void el_indice_nombra_cada_herramienta_diferida() throws IOException {
		String prompt = prompt();
		for (String nombre : List.of("autorizaciones", "casos_persona", "estado_del_paciente",
				"seguimiento_de_mis_pacientes", "ficha_paciente", "ficha_practica",
				"buscar_oferta", "disponibilidad", "agenda_espera_y_series", "horarios", "espacios", "clases",
				"pases", "catalogo", "egresos", "presentaciones", "reporte", "notificaciones", "portal",
				"consulta_sql")) {
			assertThat(prompt).contains("\n- " + nombre);
		}
		assertThat(prompt).contains("consulta_sql_clinica");
	}

	/** El turno se propone con lo dicho: sin fecha u hora el sistema las pide (AKINE-asistente-acciones §6.7). */
	@Test
	void el_prompt_dice_que_el_turno_no_inventa_fecha_ni_hora() throws IOException {
		assertThat(prompt()).contains("agendale a Juan kinesiología el martes a las 10 con Laura",
				"Para dar un turno (tipo TURNO)", "no los completes ni los busques con disponibilidad");
	}

	private String prompt() throws IOException {
		try (var entrada = getClass().getResourceAsStream("/asistente/prompt-agente.txt")) {
			return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
		}
	}
}
