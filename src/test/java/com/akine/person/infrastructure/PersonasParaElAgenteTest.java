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
class PersonasParaElAgenteTest {
 @Test void cuenta_coincidencias_en_todas_las_paginas_antes_de_limitar() {
  var personas = mock(PersonaService.class); var permisos = mock(PermissionEvaluator.class);
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
  var p = mock(PersonaView.class); when(p.nombre()).thenReturn("Alba"); when(p.apellido()).thenReturn("Solar");
  when(personas.buscar(any(), any(), eq(0), eq(10))).thenReturn(new PersonaPagina(List.of(), 0));
  when(personas.buscar(any(), any(), eq(0), eq(50))).thenReturn(new PersonaPagina(Collections.nCopies(50, p), 52));
  when(personas.buscar(any(), any(), eq(1), eq(50))).thenReturn(new PersonaPagina(List.of(p, p), 52));
  var r = new PersonasParaElAgente(personas, permisos).ejecutar(new ActorDelAsistente(1, false, 2L, 3L, "ADMIN"), Map.of("texto", "Alba Solar"), new ContextoDeConsulta(LocalDate.of(2026, 1, 1), ZoneId.of("UTC"), null));
  assertThat(r.filas()).hasSize(10); assertThat(r.filas().getFirst().get("persona")).isEqualTo("Solar, Alba"); assertThat(r.advertencias()).anyMatch(a -> a.contains("52") && a.contains("10"));
 }
}
