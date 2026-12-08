package com.akine.activity.infrastructure;

import com.akine.activity.application.ProductoService;
import com.akine.activity.application.ProductoView;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductosParaAsistenteAdapterTest {

	@Test
	void el_producto_sigue_viajando_como_nombre() {
		var servicio = mock(ProductoService.class);
		var producto = mock(ProductoView.class);
		when(producto.nombre()).thenReturn("Pack diez");
		when(servicio.listar(any(), eq(3L), anyBoolean())).thenReturn(List.of(producto));

		var filas = new ProductosParaAsistenteAdapter(servicio).buscar(new ActorDelAsistente(1, false, 2L, 3L, "ADMIN"),
				"pack", new ContextoDeConsulta(LocalDate.of(2026, 1, 1), ZoneId.of("UTC"), null));

		assertThat(filas).singleElement().satisfies(f -> assertThat(f.get("nombre")).isEqualTo("Pack diez"));
	}
}
