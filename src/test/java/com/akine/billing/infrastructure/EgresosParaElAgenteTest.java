package com.akine.billing.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.billing.application.*;
import com.akine.organization.spi.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EgresosParaElAgenteTest {
	final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	final EgresoService egresos = mock(EgresoService.class);
	final EgresosParaElAgente herramienta = new EgresosParaElAgente(permisos, egresos);
	final ActorDelAsistente actor = new ActorDelAsistente(1, false, 2L, 3L, "ADMIN");
	final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 4, 12), ZoneId.of("UTC"), null);
	@Test void permiso_y_vacio_son_distintos() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(actor, Map.of(), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(egresos);
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		var r = herramienta.ejecutar(actor, Map.of(), ctx);
		assertThat(r.sinPermiso()).isFalse(); assertThat(r.filas()).isEmpty();
	}
	@Test void filtra_y_totaliza_todas_las_paginas_por_moneda() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		var e = mock(EgresoView.class); when(e.id()).thenReturn(9L); when(e.moneda()).thenReturn("ARS");
		when(e.estado()).thenReturn("CONFIRMADO");
		when(e.importeTotal()).thenReturn(BigDecimal.TEN); when(e.saldoPendiente()).thenReturn(BigDecimal.ONE);
		when(e.registradoEn()).thenReturn(Instant.parse("2026-04-10T12:00:00Z"));
		when(egresos.buscar(any(), eq(3L), eq("CONFIRMADO"), eq("INSUMOS"), isNull(), any(), any(), eq(200), eq(0))).thenReturn(Collections.nCopies(200, e));
		when(egresos.buscar(any(), eq(3L), eq("CONFIRMADO"), eq("INSUMOS"), isNull(), any(), any(), eq(200), eq(200))).thenReturn(List.of(e));
		var r = herramienta.ejecutar(actor, Map.of("desde", "2026-04-01", "hasta", "2026-04-12", "estado", "CONFIRMADO", "categoria", "INSUMOS"), ctx);
		// El detalle sigue en filas; los totales van al resumen y no como fila.
		assertThat(r.filas()).hasSize(30).allSatisfy(f -> assertThat(f).containsKey("egreso_id")
				.containsEntry("dia", Periodo.dia(LocalDate.of(2026, 4, 10))).doesNotContainKey("tipo"));
		assertThat(r.resumen()).isEqualTo(Map.of("importe_confirmado_ars", new BigDecimal("2010"),
				"saldo_pendiente_confirmado_ars", new BigDecimal("201")));
		assertThat(r.advertencias()).anyMatch(a -> a.contains("201 resultados"));
		verify(egresos).buscar(any(), eq(3L), eq("CONFIRMADO"), eq("INSUMOS"), isNull(), eq(LocalDate.of(2026, 4, 1)), eq(ctx.hoy()), eq(200), eq(0));
	}
}
