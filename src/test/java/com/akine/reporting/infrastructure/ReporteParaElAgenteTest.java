package com.akine.reporting.infrastructure;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.reporting.application.*;
import com.akine.reporting.spi.ReporteCode;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class ReporteParaElAgenteTest {
 @Test void informa_periodo_y_deniega_secciones_omitidas() {
  var servicio = mock(ReporteService.class); var permisos = mock(PermissionEvaluator.class);
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
  var herramienta = new ReporteParaElAgente(servicio, permisos);
  var actor = new ActorDelAsistente(1, false, 2L, 3L, "ADMIN"); var hoy = LocalDate.of(2026, 3, 15);
  var ctx = new ContextoDeConsulta(hoy, ZoneId.of("UTC"), null);
  var omitida = new ReporteView.SeccionOmitida("caja", "caja:read");
  when(servicio.generar(any(), anyLong(), any(), any(), any())).thenReturn(
   new ReporteView(ReporteCode.TURNOS, 3, hoy, hoy, "UTC", Instant.EPOCH, List.of(), List.of(), List.of()),
   new ReporteView(ReporteCode.TURNOS, 3, hoy, hoy, "UTC", Instant.EPOCH, List.of(), List.of(omitida), List.of()));
  assertThat(herramienta.ejecutar(actor, Map.of("codigo", "TURNOS"), ctx).advertencias()).contains("Período consultado: del 2026-03-01 al 2026-03-31.");
  assertThat(herramienta.ejecutar(actor, Map.of("codigo", "TURNOS"), ctx).sinPermiso()).isTrue();
 }
}
