package com.akine.person.infrastructure;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.person.application.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class DatosDePersonaParaElAgenteTest {
 @Test void identifica_cobertura_y_advierte_si_solo_hay_vencidas() {
  var personas = mock(PersonaService.class); var coberturas = mock(CoberturaPacienteService.class); var permisos = mock(PermissionEvaluator.class);
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
  var persona = mock(PersonaView.class); when(persona.id()).thenReturn(8L); when(persona.apellido()).thenReturn("Solar"); when(persona.nombre()).thenReturn("Alba"); when(personas.ver(any(), eq(8L))).thenReturn(persona);
  var vigente = mock(CoberturaView.class); when(vigente.id()).thenReturn(9L); when(vigente.vigente()).thenReturn(true);
  var vencida = mock(CoberturaView.class); when(vencida.vigenciaHasta()).thenReturn(LocalDate.of(2025, 12, 31));
  when(coberturas.listar(any(), eq(8L), any(), any())).thenReturn(List.of(vigente), List.of(vencida));
  var herramienta = new DatosDePersonaParaElAgente(personas, coberturas, permisos);
  var actor = new ActorDelAsistente(1, false, 2L, 3L, "ADMIN"); var ctx = new ContextoDeConsulta(LocalDate.of(2026, 1, 1), ZoneId.of("UTC"), null);
  var fila = herramienta.ejecutar(actor, Map.of("persona_id", 8), ctx).filas().getFirst();
  assertThat(fila.get("persona")).isEqualTo("Solar, Alba");
  assertThat((List<?>) fila.get("coberturas_vigentes")).singleElement().satisfies(c -> assertThat(((Map<?, ?>) c).get("cobertura_id")).isEqualTo(9L));
  assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 8), ctx).advertencias()).anyMatch(a -> a.contains("vencidas"));
 }
}
