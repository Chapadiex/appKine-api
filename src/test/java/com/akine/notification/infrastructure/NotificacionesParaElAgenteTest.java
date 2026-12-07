package com.akine.notification.infrastructure;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.notification.application.ConsultaDeNotificacionesService;
import com.akine.notification.domain.OutboxStatus;
import com.akine.notification.spi.NotificationType;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class NotificacionesParaElAgenteTest {
 private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
 private final ConsultaDeNotificacionesService servicio = mock(ConsultaDeNotificacionesService.class);
 private final NotificacionesParaElAgente herramienta = new NotificacionesParaElAgente(permisos, servicio);
 private final ActorDelAsistente actor = new ActorDelAsistente(11, false, 7L, 3L, "ADMINISTRADOR");
 private final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026,12,5), ZoneId.of("America/Argentina/Cordoba"), null);
 private ConsultaDeNotificacionesService.NotificacionResumen fila(Instant fecha) { return new ConsultaDeNotificacionesService.NotificacionResumen(1, NotificationType.TURNO_RESERVADO, "a***@ejemplo.org", OutboxStatus.FALLIDA, true, 1, 3, "error seguro", fecha, fecha, null, null); }
 @Test void deniega_antes_de_leer() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION), PermissionDecision.concedida("CONSULTORIO", false));
  assertThat(herramienta.ejecutar(actor, Map.of(), ctx).sinPermiso()).isTrue();
  assertThat(herramienta.ejecutar(actor, Map.of(), ctx).sinPermiso()).isTrue();
  verifyNoInteractions(servicio);
 }
 @Test void filtra_periodo_estado_y_trunca() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
  var filas = new ArrayList<>(Collections.nCopies(31, fila(Instant.parse("2026-12-05T03:30:00Z"))));
  filas.add(fila(Instant.parse("2026-12-05T02:59:00Z")));
  when(servicio.listar(any(), eq(7L), eq(List.of(OutboxStatus.FALLIDA)), eq(0), eq(100))).thenReturn(new PageImpl<>(filas));
  var r = herramienta.ejecutar(actor, Map.of("estado", "fallida", "desde", "2026-12-05"), ctx);
  assertThat(r.filas()).hasSize(30).first().satisfies(f -> assertThat(f).containsEntry("tipo", "TURNO_RESERVADO").containsEntry("fecha", "2026-12-05 00:30").containsEntry("destinatario", "a***@ejemplo.org").containsEntry("estado", "FALLIDA"));
  assertThat(r.advertencias()).anyMatch(a -> a.contains("31") && a.contains("30")).anyMatch(a -> a.contains("2026-12-05"));
 }
 @Test void estado_invalido_es_claro() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
  assertThatThrownBy(() -> herramienta.ejecutar(actor, Map.of("estado", "otro"), ctx)).hasMessageContaining("Estado inválido");
  assertThat(herramienta.esquemaEntrada()).contains("ENVIADA", "FALLIDA");
 }
 @Test void vacio() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
  when(servicio.listar(any(), eq(7L), anyCollection(), eq(0), eq(100))).thenReturn(Page.empty());
  assertThat(herramienta.ejecutar(actor, Map.of(), ctx).filas()).isEmpty();
 }
}
