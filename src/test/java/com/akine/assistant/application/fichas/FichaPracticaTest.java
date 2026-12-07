package com.akine.assistant.application.fichas;

import com.akine.assistant.application.CatalogoDeHerramientas;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FichaPracticaTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 12, 7),
			ZoneId.of("America/Argentina/Cordoba"), null);

	private static HerramientaDelAgente parte(String nombre, ResultadoDeHerramienta resultado) {
		HerramientaDelAgente parte = mock(HerramientaDelAgente.class);
		when(parte.nombre()).thenReturn(nombre);
		when(parte.disponiblePara(ACTOR)).thenReturn(true);
		when(parte.descripcion()).thenReturn(nombre);
		when(parte.esquemaEntrada()).thenReturn("{\"type\":\"object\"}");
		when(parte.ejecutar(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any())).thenReturn(resultado);
		return parte;
	}

	@Test
	void el_precio_particular_es_resumen_de_la_ficha_y_no_una_fila() {
		Map<String, Object> particular = Map.of("precio_particular", "18000.00", "moneda", "ARS");
		CatalogoDeHerramientas catalogo = new CatalogoDeHerramientas(List.of(
				parte("buscar_oferta", new ResultadoDeHerramienta(List.of(Map.of("nombre", "Kinesiología")),
						List.of(), null, false)),
				parte("arancel_vigente", new ResultadoDeHerramienta(List.of(),
						List.of("Datos vigentes al 2026-12-07."), null, false, particular))));
		ObjectProvider<CatalogoDeHerramientas> proveedor = mock(ObjectProvider.class);
		when(proveedor.getObject()).thenReturn(catalogo);

		ResultadoDeHerramienta r = new FichaPractica(proveedor)
				.ejecutar(ACTOR, Map.of("oferta", "Kinesiología"), CTX);

		assertThat(r.resumen()).isEqualTo(particular);
		assertThat(r.filas()).extracting(f -> f.get("seccion")).containsExactly("buscar_oferta");
		// La vigencia viaja como advertencia: de ahi salen el marcador y el aviso de la respuesta por codigo.
		assertThat(r.advertencias()).containsExactly("Datos vigentes al 2026-12-07.");
	}
}
