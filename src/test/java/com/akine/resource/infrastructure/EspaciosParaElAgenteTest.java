package com.akine.resource.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.resource.application.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EspaciosParaElAgenteTest {
	final EspacioService servicio = mock(EspacioService.class);
	final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	final EspaciosParaElAgente herramienta = new EspaciosParaElAgente(servicio, permisos);
	final ActorDelAsistente actor = new ActorDelAsistente(1, false, 10L, 20L, "ORG_ADMIN");
	final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 12, 3), ZoneId.of("America/Argentina/Cordoba"), null);
	void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	EspacioView espacio(long id) { return new EspacioView(id, 10, 20, "Box " + id, "BOX", 2, null, Instant.EPOCH, null, "ACTIVO", true, null, null, 0); }
	@Test void denegadoSinLectura() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "lista"), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio);
	}
	@Test void alcancePropioSeDeniega() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("OWN", false));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "lista"), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio);
	}
	@Test void filtraEnLaSedeYDevuelveCampos() {
		conceder();
		when(servicio.list(any(), eq(10L), eq(20L), eq(EspacioEstadoFiltro.TODOS))).thenReturn(List.of(espacio(3), espacio(4)));
		var r = herramienta.ejecutar(actor, Map.of("tipo", "lista", "espacio_id", 4), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("espacio_id", 4L).containsEntry("espacio", "Box 4").containsEntry("tipo", "BOX").containsEntry("capacidad", 2).containsEntry("activo", true));
	}
	@Test void limitaYComunicaTotal() {
		conceder();
		when(servicio.list(any(), anyLong(), anyLong(), any())).thenReturn(IntStream.range(0, 35).mapToObj(this::espacio).toList());
		var r = herramienta.ejecutar(actor, Map.of("tipo", "lista"), ctx);
		assertThat(r.filas()).hasSize(30);
		assertThat(r.advertencias()).contains("Hay 35 resultados; muestro los primeros 30.");
	}
	@Test void vacioYAdvertenciaDeOcupacionConPeriodo() {
		conceder();
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "lista"), ctx).filas()).isEmpty();
		var r = herramienta.ejecutar(actor, Map.of("tipo", "ocupacion", "fecha", "2026-12-05"), ctx);
		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).contains("Período consultado: del 2026-12-05 al 2026-12-05.", "La ocupación de boxes no está disponible para el asistente");
		assertThat(herramienta.esquemaEntrada()).contains("ocupacion");
	}
}
