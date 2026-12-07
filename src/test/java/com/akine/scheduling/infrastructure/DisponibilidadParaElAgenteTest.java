package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.*;
import com.akine.scheduling.application.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DisponibilidadParaElAgenteTest {
	final DisponibilidadDeTurnosService servicio = mock(DisponibilidadDeTurnosService.class);
	final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	final ConsultorioMembershipDirectory memberships = mock(ConsultorioMembershipDirectory.class);
	final DisponibilidadParaElAgente herramienta = new DisponibilidadParaElAgente(servicio, ofertas, permisos, memberships);
	final ActorDelAsistente actor = new ActorDelAsistente(1, false, 10L, 20L, "ORG_ADMIN");
	final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 12, 3), ZoneId.of("America/Argentina/Cordoba"), null);
	void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	@Test void denegadoNoLee() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(actor, Map.of(), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio, ofertas);
	}
	void propio() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ACTIVIDAD_PROPIA", false));
		when(memberships.findByAccount(10, 1)).thenReturn(List.of(new ConsultorioMembershipSnapshot(
				7, 1, 10, 20L, "PROFESIONAL", "ACTIVA", Instant.EPOCH, null, true, true)));
	}
	@Test void alcancePropioBuscaSoloSuAgenda() {
		propio();
		var hueco = new DisponibilidadView.HorarioDisponibleView(Instant.parse("2026-12-04T18:30:00Z"), null, 7L, "Profesional Prueba", null, null, 1);
		when(servicio.buscar(any(), anyLong(), any())).thenReturn(new DisponibilidadView(4, "Servicio", 30, false, "UTC", null, false, List.of(), List.of(hueco)));
		var resultado = herramienta.ejecutar(actor, Map.of("oferta_id", 4, "desde", "manana"), ctx);
		assertThat(resultado.sinPermiso()).isFalse();
		assertThat(resultado.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("profesional", "Profesional Prueba"));
		verify(servicio).buscar(any(), eq(20L), argThat(b -> b.profesionalId() == 7 && b.desde().equals(ctx.hoy().plusDays(1))));
	}
	@Test void alcancePropioDeniegaProfesionalAjeno() {
		propio();
		assertThat(herramienta.ejecutar(actor, Map.of("oferta_id", 4, "profesional_id", 8), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio, ofertas);
	}
	@Test void alcancePropioSinVinculoSeDeniega() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("OWN", false));
		assertThat(herramienta.ejecutar(actor, Map.of(), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio, ofertas);
	}
	@Test void filtraYLimitaConPeriodoYHoraLocal() {
		conceder();
		var horarios = IntStream.range(0, 23).mapToObj(i -> new DisponibilidadView.HorarioDisponibleView(
				Instant.parse("2026-12-03T18:30:00Z").plusSeconds(i * 3600L), null, 7L, "Profesional Prueba", null, null, 1)).toList();
		when(servicio.buscar(any(), eq(20L), any())).thenReturn(new DisponibilidadView(4, "Servicio Prueba", 30, false, "America/Argentina/Cordoba", null, false, List.of(), horarios));
		var r = herramienta.ejecutar(actor, Map.of("oferta_id", 4, "profesional_id", 7, "desde", "2026-12-03", "hasta", "2026-12-05"), ctx);
		assertThat(r.filas()).hasSize(20);
		assertThat(r.filas().getFirst()).containsEntry("dia", "jueves 03/12").containsEntry("hora", "15:30").containsEntry("oferta", "Servicio Prueba");
		assertThat(r.advertencias()).contains("Período consultado: del 2026-12-03 al 2026-12-05.", "Hay 23 resultados; muestro los primeros 20.");
		verify(servicio).buscar(any(), eq(20L), argThat(b -> b.ofertaId() == 4 && b.profesionalId() == 7 && b.hasta().equals(LocalDate.of(2026, 12, 6))));
	}
	@Test void vacioConPeriodoPorDefecto() {
		conceder();
		when(servicio.buscar(any(), anyLong(), any())).thenReturn(new DisponibilidadView(4, "Servicio", 30, false, "UTC", null, false, List.of(), List.of()));
		var r = herramienta.ejecutar(actor, Map.of("oferta_id", 4), ctx);
		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).contains("Período consultado: del 2026-12-03 al 2026-12-10.");
	}
	@Test void profesionalesElegibles() {
		conceder();
		when(servicio.profesionales(any(), eq(20L), eq(4L))).thenReturn(List.of(new ValidacionDeHorarioView.RecursoLibreView(7, "Profesional Prueba", null)));
		var r = herramienta.ejecutar(actor, Map.of("tipo", "profesionales", "oferta_id", 4), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("profesional_id", 7L));
	}
}
