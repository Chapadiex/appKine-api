package com.akine.assistant.api;

import com.akine.assistant.application.DictadoService;
import com.akine.assistant.domain.ContextoDeDictado;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La parte opcional {@code contexto} de las transcripciones llega al servicio; el resto lo cubren los IT. */
class DictadoControllerTest {

	private final DictadoService servicio = mock(DictadoService.class);
	private final MockMvc mvc = MockMvcBuilders
			.standaloneSetup(new DictadoController(servicio, mock(AsistenteApiActor.class))).build();

	private static final MockMultipartFile AUDIO = new MockMultipartFile("audio", "dictado.webm", "audio/webm",
			new byte[] {1, 2, 3});

	/** {@code contexto} es un campo de texto del formulario (sin nombre de archivo), como lo manda {@code FormData}. */
	private void subir(String... contexto) throws Exception {
		var pedido = multipart("/api/v1/consultorios/7/dictado/transcripciones").file(AUDIO);
		for (String valor : contexto) {
			pedido.param("contexto", valor);
		}
		mvc.perform(pedido).andExpect(status().isOk()).andExpect(jsonPath("$.texto").value("hola"));
	}

	private void devuelveHola() {
		when(servicio.transcribir(any(), anyLong(), any(), any(), any())).thenReturn("hola");
	}

	@Test
	void la_parte_contexto_ficha_llega_al_servicio() throws Exception {
		devuelveHola();

		subir("FICHA");

		verify(servicio).transcribir(any(), eq(7L), eq(new byte[] {1, 2, 3}), eq("audio/webm"),
				eq(ContextoDeDictado.FICHA));
	}

	@Test
	void sin_la_parte_contexto_o_con_otro_valor_es_el_comportamiento_de_siempre() throws Exception {
		devuelveHola();

		subir();
		subir("OTRA");

		verify(servicio, org.mockito.Mockito.times(2)).transcribir(any(), eq(7L), any(), eq("audio/webm"),
				eq(ContextoDeDictado.GENERAL));
	}
}
