package com.akine.resource.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.resource.application.CatalogoConceptoView;
import com.akine.resource.application.CatalogoService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PracticasParaAsistenteAdapterTest {

	@Test
	void la_practica_sigue_viajando_como_nombre() {
		var servicio = mock(CatalogoService.class);
		var practica = mock(CatalogoConceptoView.class);
		when(practica.name()).thenReturn("Ultrasonido");
		when(servicio.buscar(any(), any(), any())).thenReturn(List.of(practica));

		var filas = new PracticasParaAsistenteAdapter(servicio).buscar(new ActorDelAsistente(1, false, 2L, 3L, "ADMIN"),
				"ultra", new ContextoDeConsulta(LocalDate.of(2026, 1, 1), ZoneId.of("UTC"), null));

		assertThat(filas).singleElement().satisfies(f -> assertThat(f.get("nombre")).isEqualTo("Ultrasonido"));
	}
}
