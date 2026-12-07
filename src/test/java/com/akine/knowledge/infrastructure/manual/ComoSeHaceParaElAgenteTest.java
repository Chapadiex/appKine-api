package com.akine.knowledge.infrastructure.manual;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.akine.knowledge.application.manual.IndiceDelManual;
import com.akine.knowledge.application.manual.PasajeEncontrado;
import com.akine.knowledge.application.manual.VisibilidadDelManual;
import com.akine.knowledge.domain.manual.TipoDePasaje;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

@SuppressWarnings("unchecked")
class ComoSeHaceParaElAgenteTest {

	private final ComoSeHaceParaElAgente herramienta = new ComoSeHaceParaElAgente(
			new IndiceDelManual(new PathMatchingResourcePatternResolver(), mock(ObjectProvider.class)),
			mock(VisibilidadDelManual.class));

	@Test
	void descripcion_deriva_consultas_de_cobertura() {
		assertThat(herramienta.descripcion()).contains("afiliado", "coseguro", "arancel_vigente")
				.hasSizeLessThanOrEqualTo(300);
	}

	@Test
	void unaPreguntaDeComoNoCompiteConElGlosario() {
		List<PasajeEncontrado> candidatos = herramienta.candidatos("¿cómo cierro la atención de la sesión?",
				f -> true, null);

		assertThat(candidatos).noneMatch(p -> p.pasaje().tipo() == TipoDePasaje.TERMINO);
		assertThat(candidatos).extracting(p -> p.pasaje().id()).contains("atencion#cerrar-la-atencion");
	}

	@Test
	void unaPreguntaDeDefinicionSiVeElGlosario() {
		List<PasajeEncontrado> candidatos = herramienta.candidatos("¿qué significa sesión o atención?", f -> true,
				null);

		assertThat(candidatos).anyMatch(p -> p.pasaje().tipo() == TipoDePasaje.TERMINO);
	}

	@Test
	void elPasajeSaleSinLasCapturasParaCitarloConSuMarcador() {
		PasajeEncontrado abrir = herramienta.candidatos("¿cómo abro la caja?", f -> true, null).stream()
				.filter(p -> p.pasaje().id().equals("caja-diaria#abrir-la-caja")).findFirst().orElseThrow();
		assertThat(abrir.pasaje().markdown()).contains("![");

		assertThat(String.valueOf(ComoSeHaceParaElAgente.fila(abrir).get("texto"))).doesNotContain("![")
				.contains("Saldo inicial");
	}

	@Test
	void entregaCuatroPasajes() {
		VisibilidadDelManual visibilidad = mock(VisibilidadDelManual.class);
		org.mockito.Mockito.when(visibilidad.para(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong(),
				org.mockito.ArgumentMatchers.anyLong())).thenReturn(f -> true);
		ComoSeHaceParaElAgente conTodo = new ComoSeHaceParaElAgente(
				new IndiceDelManual(new PathMatchingResourcePatternResolver(), mock(ObjectProvider.class)), visibilidad);

		var r = conTodo.ejecutar(new com.akine.assistant.spi.ActorDelAsistente(1L, false, 2L, 3L, "ADMIN"),
				java.util.Map.of("pregunta", "cómo registro el pago, el débito y la retención de un lote de presentaciones"),
				new com.akine.assistant.spi.ContextoDeConsulta(java.time.LocalDate.of(2026, 12, 6), java.time.ZoneId.of("UTC"), null));

		assertThat(r.filas()).hasSize(4);
		assertThat(r.filas()).as("toda la pregunta es de una ficha: se completa con sus pasajes")
				.allMatch(f -> "presentaciones".equals(f.get("ficha")));
	}

	@Test
	void unaFichaMuyParecidaNoTapaAOtraYSiTodoEsDeUnaFichaSeCompleta() {
		List<PasajeEncontrado> todos = herramienta.candidatos("cómo edito los datos de una obra social", f -> true, null);
		var porFicha = todos.stream().collect(java.util.stream.Collectors.groupingBy(p -> p.ficha().id()));
		String muchas = porFicha.entrySet().stream().filter(e -> e.getValue().size() >= 3).map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
		List<PasajeEncontrado> mezcla = new java.util.ArrayList<>(porFicha.get(muchas).subList(0, 3));
		PasajeEncontrado otra = todos.stream().filter(p -> !p.ficha().id().equals(muchas)).findFirst().orElseThrow();
		mezcla.add(otra);

		assertThat(ComoSeHaceParaElAgente.variados(mezcla)).hasSize(4).contains(otra);
		assertThat(ComoSeHaceParaElAgente.variados(porFicha.get(muchas))).hasSize(Math.min(4, porFicha.get(muchas).size()))
				.allMatch(p -> p.ficha().id().equals(muchas));
		List<PasajeEncontrado> cinco = new java.util.ArrayList<>(porFicha.get(muchas).subList(0, 3));
		cinco.add(otra);
		assertThat(ComoSeHaceParaElAgente.variados(cinco)).as("mantiene el orden de la búsqueda").containsExactlyElementsOf(cinco);
	}
}
