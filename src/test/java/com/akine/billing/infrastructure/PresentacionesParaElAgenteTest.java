package com.akine.billing.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.billing.application.*;
import com.akine.organization.spi.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PresentacionesParaElAgenteTest {
 private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
 private final PresentacionService lotes = mock(PresentacionService.class);
 private final LiquidacionService cuentas = mock(LiquidacionService.class);
 private final PresentacionesParaElAgente herramienta = new PresentacionesParaElAgente(permisos, lotes, cuentas);
 private final ActorDelAsistente actor = new ActorDelAsistente(9, false, 12L, 18L, "ADMINISTRATIVO");
 private final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 4, 8), ZoneId.of("UTC"), null);
 private void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
 @Test void deniegaSinPermiso() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
  assertThat(herramienta.ejecutar(actor, Map.of("tipo", "lotes"), ctx).sinPermiso()).isTrue();
  verifyNoInteractions(lotes, cuentas);
 }
 @Test void filtraLotesConElActorYPeriodo() {
  conceder();
  herramienta.ejecutar(actor, Map.of("tipo", "lotes", "financiador_id", 41, "desde", "2026-03-01", "hasta", "2026-03-31"), ctx);
  verify(lotes).buscar(argThat(a -> a.contextOrganizationId().equals(12L) && a.consultorioId().equals(18L)), eq(18L), isNull(), eq(41L), eq(LocalDate.of(2026, 3, 1)), eq(LocalDate.of(2026, 3, 31)), eq(31), eq(0));
 }
 @Test void cuentaExponeTotalesYTramosSinRecalcular() {
  conceder(); var valor = new BigDecimal("145.00");
  when(cuentas.estadoDeCuenta(any(), eq(18L), eq(41L))).thenReturn(new LiquidacionService.EstadoDeCuenta(41, "Financiador sintético", valor, valor, valor, valor, valor, valor, 3,
   List.of(new LiquidacionService.TramoDeAntiguedad("MAS_DE_90", valor, 2)), List.of(), List.of()));
  var r = herramienta.ejecutar(actor, Map.of("tipo", "estado_cuenta", "financiador_id", 41), ctx);
  assertThat(r.resumen()).containsOnlyKeys("presentado", "debitado", "retenido", "cobrado", "saldo", "sin_presentar", "prestaciones_sin_presentar")
   .containsEntry("retenido", valor).containsEntry("prestaciones_sin_presentar", 3);
  assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("tramo", "MAS_DE_90").containsEntry("saldo", valor)
   .containsEntry("financiador", "Financiador sintético"));
  assertThat(r.advertencias()).contains("El estado de cuenta comprende toda la organización, al 2026-04-08.",
   "El estado de cuenta no distingue moneda: si el financiador opera en más de una, las cifras las suman juntas.");
  verify(cuentas).estadoDeCuenta(argThat(a -> a.contextOrganizationId().equals(12L)), eq(18L), eq(41L));
  assertThatThrownBy(() -> herramienta.ejecutar(actor, Map.of("tipo", "estado_cuenta", "financiador_id", 41, "desde", "hoy"), ctx)).isInstanceOf(IllegalArgumentException.class);
 }
}
