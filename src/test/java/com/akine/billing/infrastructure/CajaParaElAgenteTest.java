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

class CajaParaElAgenteTest {
	final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	final CajaService caja = mock(CajaService.class);
	final MovimientoCajaService movimientos = mock(MovimientoCajaService.class);
	final CobroService cobros = mock(CobroService.class);
	final CajaParaElAgente herramienta = new CajaParaElAgente(permisos, caja, movimientos, cobros);
	final ActorDelAsistente actor = new ActorDelAsistente(1, false, 2L, 3L, "ADMIN");
	final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 3, 3), ZoneId.of("America/Argentina/Buenos_Aires"), null);
	void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	MovimientoCajaView movimiento(long id, String medio) { return new MovimientoCajaView(id, 1L, ctx.hoy(), "INGRESO", medio,
			BigDecimal.TEN, "ARS", true, "cobro", null, "COBRO", id, null, Instant.parse("2026-03-03T15:00:00Z"), 1); }
	@Test void deniega_antes_de_leer() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "movimientos"), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(movimientos, cobros, caja);
	}
	@Test void filtra_medio_periodo_y_limita_con_total() {
		conceder();
		List<MovimientoCajaView> lista = new ArrayList<>();
		for (int i = 0; i < 35; i++) lista.add(movimiento(i, "EFECTIVO"));
		lista.add(movimiento(40, "TRANSFERENCIA"));
		when(movimientos.buscar(any(), eq(3L), isNull(), eq(ctx.hoy()), isNull(), eq(200), eq(0))).thenReturn(lista);
		var r = herramienta.ejecutar(actor, Map.of("tipo", "movimientos", "medio", "EFECTIVO"), ctx);
		// El total va primero y cuenta los 35, aunque la lista se recorte a 30.
		assertThat(r.filas()).hasSize(31).allSatisfy(f -> assertThat(f.get("medio")).isEqualTo("EFECTIVO"));
		assertThat(r.filas().get(0)).containsEntry("tipo", "TOTAL").containsEntry("total", new BigDecimal("350"))
				.containsEntry("cantidad", 35L);
		assertThat(r.advertencias()).anyMatch(a -> a.contains("35 resultados")).contains("Período consultado: del 2026-03-03 al 2026-03-03.");
		assertThat(r.resumen()).isEqualTo(Map.of("ingresos", new BigDecimal("350"), "egresos", BigDecimal.ZERO,
				"total", new BigDecimal("350"), "cantidad", 35L, "moneda", "ARS"));
		assertThat(r.filas().get(1).get("fecha")).isEqualTo("2026-03-03 12:00");
	}
	@Test void vacio_y_cobros_de_otra_sede() {
		conceder();
		var c = mock(CobroView.class); when(c.consultorioId()).thenReturn(4L);
		when(cobros.deLaPersona(any(), eq(3L), eq(9L))).thenReturn(List.of(c));
		var r = herramienta.ejecutar(actor, Map.of("tipo", "cobros_persona", "persona_id", 9), ctx);
		assertThat(r.filas()).isEmpty(); assertThat(r.advertencias()).hasSize(1);
	}
	JornadaCajaView jornada(long id, String estado, String ingreso) {
		var j = mock(JornadaCajaView.class);
		when(j.id()).thenReturn(id); when(j.estado()).thenReturn(estado); when(j.moneda()).thenReturn("ARS");
		when(j.fechaNegocio()).thenReturn(ctx.hoy());
		when(j.totalesPorMedio()).thenReturn(List.of(new JornadaCajaView.TotalPorMedio("EFECTIVO", new BigDecimal(ingreso), true,
				new BigDecimal(ingreso), BigDecimal.ZERO, 2)));
		return j;
	}
	@Test void resumen_usa_totales_de_jornada_con_reversion_y_avisa_si_abierta() {
		conceder(); var j = jornada(1, "ABIERTA", "10");
		when(caja.historico(any(), eq(3L), isNull(), eq(ctx.hoy()), eq(ctx.hoy()), eq(200), eq(0))).thenReturn(List.of(j));
		when(caja.ver(any(), eq(3L), eq(1L))).thenReturn(j);
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx);
		assertThat(r.filas()).anySatisfy(f -> { assertThat(f.get("ingresos")).isEqualTo(BigDecimal.TEN); assertThat(f.get("estado")).isEqualTo("ABIERTA"); });
		assertThat(r.advertencias()).anyMatch(a -> a.contains("pueden cambiar"));
		// Con una sola jornada no hay filas TOTAL, pero el total de la consulta va al resumen.
		assertThat(r.filas()).noneMatch(f -> "TOTAL".equals(f.get("tipo")));
		assertThat(r.resumen()).containsEntry("total", BigDecimal.TEN).containsEntry("cantidad", 2L);
		verifyNoInteractions(movimientos);
	}
	@Test void resumen_suma_varias_jornadas_incluso_del_mismo_dia() {
		conceder(); var a = jornada(1, "CERRADA", "10"); var b = jornada(2, "CERRADA", "7");
		when(caja.historico(any(), eq(3L), isNull(), eq(ctx.hoy()), eq(ctx.hoy()), eq(200), eq(0))).thenReturn(List.of(a, b));
		when(caja.ver(any(), eq(3L), eq(1L))).thenReturn(a); when(caja.ver(any(), eq(3L), eq(2L))).thenReturn(b);
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx);
		assertThat(r.filas()).hasSize(5).anySatisfy(f -> { assertThat(f.get("tipo")).isEqualTo("TOTAL"); assertThat(f.get("total")).isEqualTo(new BigDecimal("17")); });
	}
	@Test void varios_medios_y_monedas_van_separados_en_el_resumen() {
		conceder(); var a = jornada(1, "CERRADA", "10"); var b = jornada(2, "CERRADA", "7"); when(b.moneda()).thenReturn("USD");
		when(caja.historico(any(), eq(3L), isNull(), eq(ctx.hoy()), eq(ctx.hoy()), eq(200), eq(0))).thenReturn(List.of(a, b));
		when(caja.ver(any(), eq(3L), eq(1L))).thenReturn(a); when(caja.ver(any(), eq(3L), eq(2L))).thenReturn(b);
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx);
		assertThat(r.resumen()).containsEntry("total_ars", BigDecimal.TEN).containsEntry("total_usd", new BigDecimal("7"))
				.containsEntry("cantidad_usd", 2L).doesNotContainKeys("total", "moneda");
		// El desglose por medio y el arqueo siguen como filas.
		assertThat(r.filas()).filteredOn(f -> "TOTAL".equals(f.get("tipo"))).hasSize(2);
		assertThat(r.filas()).filteredOn(f -> "ARQUEO".equals(f.get("tipo"))).hasSize(2)
				.allSatisfy(f -> assertThat(f).containsEntry("dia", Periodo.dia(ctx.hoy())));
	}
	@Test void sin_jornadas_y_mas_de_31_dias_declara_el_periodo_de_los_movimientos() {
		conceder();
		when(movimientos.buscar(any(), eq(3L), isNull(), eq(LocalDate.of(2026, 1, 1)), isNull(), eq(200), eq(0)))
				.thenReturn(List.of(movimiento(1, "TRANSFERENCIA")));
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen", "desde", "2026-01-01"), ctx);
		assertThat(r.advertencias()).contains("Período consultado: del 2026-01-01 al 2026-01-31.",
				"Movimientos limitados a 31 días, hasta el 2026-01-31.").noneMatch(a -> a.contains("2026-03-03"));
		assertThat(r.resumen()).containsEntry("total", BigDecimal.TEN);
	}
	@Test void resumen_sin_permiso_no_lee_caja() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(caja, movimientos, cobros);
	}
	@Test void movimientos_muestra_reversion() {
		conceder(); var m = new MovimientoCajaView(2, 1L, ctx.hoy(), "REVERSION_DE_INGRESO", "EFECTIVO", BigDecimal.TEN,
				"ARS", true, "reversion", null, "REVERSION", 1L, 1L, Instant.parse("2026-03-03T15:00:00Z"), 1);
		when(movimientos.buscar(any(), eq(3L), isNull(), eq(ctx.hoy()), isNull(), eq(200), eq(0))).thenReturn(List.of(m));
		var filas = herramienta.ejecutar(actor, Map.of("tipo", "movimientos"), ctx).filas();
		assertThat(filas.get(1).get("reversion_de")).isEqualTo(1L);
		// La reversión de un ingreso descuenta del total.
		assertThat(filas.get(0)).containsEntry("ingresos", new BigDecimal("-10")).containsEntry("total", new BigDecimal("-10"))
				.containsEntry("medio", "EFECTIVO");
	}
	@Test void desde_solo_termina_hoy_y_limita_dias() {
		conceder();
		var r = herramienta.ejecutar(actor, Map.of("tipo", "movimientos", "desde", "2026-01-01"), ctx);
		// El periodo declarado es el leido, no el pedido.
		assertThat(r.advertencias()).contains("Período consultado: del 2026-01-01 al 2026-01-31.",
				"Movimientos limitados a 31 días, hasta el 2026-01-31.").noneMatch(a -> a.contains("2026-03-03"));
		verify(movimientos, times(31)).buscar(any(), eq(3L), isNull(), any(), isNull(), eq(200), eq(0));
	}
	@Test void arqueos_y_totales_no_se_pierden_al_limitar() {
		conceder(); List<JornadaCajaView> jornadas = new ArrayList<>();
		for (long id = 1; id <= 32; id++) {
			var j = jornada(id, "CERRADA", "2"); jornadas.add(j);
			when(j.saldoInicial()).thenReturn(BigDecimal.TEN); when(j.saldoTeorico()).thenReturn(new BigDecimal("12"));
			when(j.saldoDeclarado()).thenReturn(id == 1 ? new BigDecimal("13") : new BigDecimal("11"));
			when(j.diferencia()).thenReturn(id == 1 ? BigDecimal.ONE : BigDecimal.ONE.negate());
			when(j.motivoDiferencia()).thenReturn("Conteo"); when(caja.ver(any(), eq(3L), eq(id))).thenReturn(j);
		}
		when(caja.historico(any(), eq(3L), isNull(), eq(ctx.hoy()), eq(ctx.hoy()), eq(200), eq(0))).thenReturn(jornadas);
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx);
		assertThat(r.filas()).hasSize(31).anySatisfy(f -> { assertThat(f.get("tipo")).isEqualTo("TOTAL"); assertThat(f.get("total")).isEqualTo(new BigDecimal("64")); });
		assertThat(r.filas()).anySatisfy(f -> { assertThat(f.get("diferencia")).isEqualTo(BigDecimal.ONE); assertThat(f.get("motivo_diferencia")).isEqualTo("Conteo"); });
		assertThat(r.filas()).anySatisfy(f -> assertThat(f.get("diferencia")).isEqualTo(BigDecimal.ONE.negate()));
	}

	@Test void resumen_sin_jornadas_da_los_totales_de_los_movimientos() {
		conceder();
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx).advertencias())
				.contains("No hubo caja abierta ni movimientos registrados en el período.");
		when(movimientos.buscar(any(), eq(3L), isNull(), eq(ctx.hoy()), isNull(), eq(200), eq(0)))
				.thenReturn(List.of(movimiento(1, "TRANSFERENCIA"), movimiento(2, "TRANSFERENCIA"), movimiento(3, "EFECTIVO")));
		var r = herramienta.ejecutar(actor, Map.of("tipo", "resumen"), ctx);
		assertThat(r.filas()).extracting(f -> f.get("medio") + " " + f.get("total")).containsExactlyInAnyOrder("TRANSFERENCIA 20", "EFECTIVO 10");
		assertThat(r.advertencias()).anyMatch(a -> a.startsWith("No hubo caja abierta en el período: los totales salen de los movimientos"));
	}
	@Test void una_pregunta_por_saldo_a_favor_se_redirige_a_deudas() {
		conceder();
		when(cobros.deLaPersona(any(), eq(3L), eq(9L))).thenReturn(List.of());
		var aFavor = new ContextoDeConsulta(ctx.hoy(), ctx.zona(), null, "cuanto tiene a favor hugo");
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "cobros_persona", "persona_id", 9), aFavor).advertencias())
				.contains(ResultadoDeHerramienta.REDIRIGE + "deudas_persona.");
		var pago = new ContextoDeConsulta(ctx.hoy(), ctx.zona(), null, "¿hugo pagó la sesión de hoy?");
		assertThat(herramienta.ejecutar(actor, Map.of("tipo", "cobros_persona", "persona_id", 9), pago).advertencias())
				.noneMatch(a -> a.startsWith(ResultadoDeHerramienta.REDIRIGE));
	}
}
