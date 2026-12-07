package com.akine.resource.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.resource.application.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HorariosParaElAgenteTest {
	final DisponibilidadService bloques = mock(DisponibilidadService.class);
	final ExcepcionService excepciones = mock(ExcepcionService.class);
	final CalendarioService calendario = mock(CalendarioService.class);
	final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	final HorariosParaElAgente herramienta = new HorariosParaElAgente(bloques, excepciones, calendario, permisos);
	final ActorDelAsistente actor = new ActorDelAsistente(7, false, 12L, 23L, "ORG_ADMIN");
	final LocalDate dia = LocalDate.of(2027, 3, 4);
	final ContextoDeConsulta ctx = new ContextoDeConsulta(dia, ZoneId.of("America/Argentina/Cordoba"), null);
	void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	@Test void deniegaSinPermisoYAlcancePropio() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION), PermissionDecision.concedida("OWN", false));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "feriados"), ctx).sinPermiso()).isTrue();
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "feriados"), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(bloques, excepciones, calendario);
	}
	@Test void semanalFiltraVigenciaYExigeProfesional() {
		conceder();
		var vigente = new BloqueView(1, 12, 23, 31, 2, LocalTime.of(9, 0), LocalTime.of(12, 0), dia.minusDays(1), null, "ACTIVO", null, null, 0, 0, null, false);
		var vencido = new BloqueView(2, 12, 23, 31, 3, LocalTime.NOON, LocalTime.of(14, 0), dia.minusDays(3), dia, "ACTIVO", null, null, 0, 0, null, false);
		when(bloques.listar(any(), eq(23L), eq(31L))).thenReturn(List.of(vigente, vencido));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "semanal", "profesional_id", 31), ctx).filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("dia_semana", 2).containsEntry("hora_desde", "09:00"));
		assertThatThrownBy(() -> herramienta.ejecutar(actor, Map.of("tipo", "semanal"), ctx)).isInstanceOf(IllegalArgumentException.class);
	}
	@Test void excepcionesDistinguenSedeYProfesional() {
		conceder();
		var e = new ExcepcionView(1, 12, 23, 31L, "CIERRE", "LICENCIA", dia, dia.plusDays(1), null, null, null, null, "ACTIVO", null, null, 0, false);
		when(excepciones.listar(any(), eq(23L), eq(dia), eq(dia.plusDays(1)), eq(31L))).thenReturn(List.of(e));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "excepciones", "profesional_id", 31), ctx).filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("alcance", "PROFESIONAL").containsEntry("motivo", "LICENCIA").containsEntry("horario", "DIA COMPLETO"));
	}
	@Test void feriadoInformaPoliticaYFinExclusivo() {
		conceder();
		when(calendario.ver(any(), eq(23L), eq(dia), eq(dia.plusDays(1)))).thenReturn(new CalendarioView(23, "AR", true, 0, true, List.of(new FeriadoView(4, "AR", dia, "Día especial", "NACIONAL"))));
		var resultado = herramienta.ejecutar(actor, Map.of("tipo", "feriados"), ctx);
		assertThat(resultado.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("feriado", "Día especial").containsEntry("cierra_por_feriado", true));
		assertThat(resultado.advertencias()).contains("Período consultado: del 2027-03-04 al 2027-03-04.");
	}
}
