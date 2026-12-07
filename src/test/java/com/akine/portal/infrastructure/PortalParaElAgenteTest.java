package com.akine.portal.infrastructure;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.portal.application.*;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class PortalParaElAgenteTest {
 private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
 private final AccesoAlPortalService servicio = mock(AccesoAlPortalService.class);
 private final PortalParaElAgente herramienta = new PortalParaElAgente(permisos, servicio);
 private final ActorDelAsistente actor = new ActorDelAsistente(11, false, 7L, 3L, "ADMINISTRADOR");
 private final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026,12,5), ZoneId.of("America/Argentina/Cordoba"), null);
 @Test void denegado_y_alcance_propio_no_leen() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION), PermissionDecision.concedida("ACTIVIDAD_PROPIA", false));
  assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 42), ctx).sinPermiso()).isTrue();
  assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 42), ctx).sinPermiso()).isTrue();
  verifyNoInteractions(servicio);
 }
 @Test void acceso_con_fecha_local_y_sin_datos_secretos() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
  when(servicio.estado(any(), eq(42L))).thenReturn(new AccesoAlPortalView(AccesoAlPortalView.Estado.ACTIVO, "privado", null, Instant.parse("2026-12-05T03:30:00Z"), null, null, null));
  assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 42), ctx).filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("estado", "ACTIVO").containsEntry("fecha", "2026-12-05 00:30").doesNotContainKey("email"));
 }
 @Test void persona_inexistente() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
  when(servicio.estado(any(), anyLong())).thenThrow(new PortalNoEncontradoException("inexistente"));
  assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 42), ctx).filas()).isEmpty();
 }
}
