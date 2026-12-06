package com.akine.activity.infrastructure;

import com.akine.activity.application.*;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import java.time.*;
import java.util.*;
import java.util.stream.LongStream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PasesParaElAgenteTest {
	private final VentaDePaseService servicio = mock(VentaDePaseService.class);
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final PasesParaElAgente herramienta = new PasesParaElAgente(servicio, permisos);
	private final ActorDelAsistente actor = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
	private final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15), ZoneId.of("America/Argentina/Cordoba"), null, null);

	private void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	private PaseView pase(long id) {
		var p = mock(PaseView.class);
		when(p.id()).thenReturn(id);
		when(p.nombre()).thenReturn("Pase sintético");
		when(p.vigenciaDesde()).thenReturn(LocalDate.of(2026, 11, 1));
		when(p.vigenciaHasta()).thenReturn(LocalDate.of(2026, 11, 30));
		when(p.creditosDisponibles()).thenReturn(4);
		when(p.vigente()).thenReturn(true);
		return p;
	}

	@Test void deniega_antes_de_leer_incluso_alcance_propio() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION), PermissionDecision.concedida("OWN", false));
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 47), ctx).sinPermiso()).isTrue();
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 47), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(servicio);
	}

	@Test void resumen_filtra_vigencia_advierte_periodo_y_muestra_saldo() {
		conceder();
		var datos = List.of(pase(1));
		when(servicio.deLaPersona(any(), eq(3L), eq(47L))).thenReturn(datos);
		var r = herramienta.ejecutar(actor, Map.of("persona_id", 47, "desde", "2026-11-10", "hasta", "2026-11-20"), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> {
			assertThat(f.get("disponibles")).isEqualTo(4);
			assertThat(f.get("vigente")).isEqualTo(true);
		});
		assertThat(r.advertencias()).contains("Período consultado: del 2026-11-10 al 2026-11-20.");
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 47, "desde", "2026-12-01"), ctx).filas()).isEmpty();
	}

	@Test void movimientos_filtra_fecha_local_y_conserva_tipo_y_saldo() {
		conceder();
		var datos = List.of(pase(1));
		when(servicio.deLaPersona(any(), eq(3L), eq(47L))).thenReturn(datos);
		var movimientos = List.of(new MovimientoPaseView(1, "CONSUMO", -1, 4, "ASISTENCIA", 1, null, null, null, Instant.parse("2026-11-11T02:00:00Z")),
				new MovimientoPaseView(2, "AJUSTE", 2, 6, "MANUAL", 1, null, null, null, Instant.parse("2026-11-12T02:00:00Z")));
		when(servicio.movimientos(any(), eq(3L), eq(1L), eq(0), eq(100))).thenReturn(new PageImpl<>(movimientos));
		var r = herramienta.ejecutar(actor, Map.of("persona_id", 47, "incluir", "movimientos", "desde", "2026-11-10"), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> {
			assertThat(f).containsEntry("pase_id", 1L).doesNotContainKey("pase").containsEntry("persona_id", 47L).containsEntry("producto", "Pase sintético");
			assertThat(f.get("fecha")).isEqualTo("2026-11-10 23:00");
			assertThat(f.get("tipo")).isEqualTo("CONSUMO");
			assertThat(f.get("saldo_resultante")).isEqualTo(4);
		});
	}

	@Test void limita_con_total_y_vacio_no_es_denegado() {
		conceder();
		var datos = LongStream.range(1, 35).mapToObj(this::pase).toList();
		when(servicio.deLaPersona(any(), eq(3L), eq(47L))).thenReturn(datos, List.of());
		var r = herramienta.ejecutar(actor, Map.of("persona_id", 47), ctx);
		assertThat(r.filas()).hasSize(30);
		assertThat(r.advertencias()).contains("Hay 34 resultados; muestro los primeros 30.");
		assertThat(r.advertencias()).anyMatch(a -> a.contains("Sin período"));
		var vacio = herramienta.ejecutar(actor, Map.of("persona_id", 47), ctx);
		assertThat(vacio.filas()).isEmpty();
		assertThat(vacio.sinPermiso()).isFalse();
	}
}
