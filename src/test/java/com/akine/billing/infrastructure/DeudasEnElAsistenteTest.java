package com.akine.billing.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionDecision;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.billing.application.CobroService;
import com.akine.billing.application.CobroView;
import com.akine.billing.application.ObligacionService;
import com.akine.billing.application.ObligacionView;
import com.akine.billing.domain.port.DeudorDelPaciente;
import com.akine.organization.spi.PermissionGuard;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** {@code deudas_persona} sin {@code persona_id}: la lista de quienes deben. */
class DeudasEnElAsistenteTest {

	private static PermissionEvaluator concedido() {
		PermissionEvaluator evaluador = mock(PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		return evaluador;
	}

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 11, 23),
			ZoneId.of("America/Argentina/Cordoba"), null);

	@Test
	void rechazoDelGuardSeInformaComoSinPermiso() {
		PermissionGuard permisos = mock(PermissionGuard.class);
		PermissionEvaluator evaluador = mock(PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));
		var herramienta = new DeudasEnElAsistente(mock(ObligacionService.class), mock(CobroService.class),
				mock(PacienteDirectory.class), permisos, evaluador);
		var catalogo = new com.akine.assistant.application.CatalogoDeHerramientas(List.of(herramienta));
		var profesional = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
		assertThat(catalogo.ejecutar("deudas_persona", profesional, Map.of("persona_id", 20), CTX).sinPermiso()).isTrue();
	}

	@Test
	void sin_persona_lista_quienes_deben_con_nombre_y_total() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		when(obligaciones.deudoresPorSede(any(), eq(3L), eq(false))).thenReturn(List.of(
				new DeudorDelPaciente(20L, new BigDecimal("30000.00"), 2, "ARS"),
				new DeudorDelPaciente(21L, new BigDecimal("5000.00"), 1, "ARS")));
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.findAll(eq(7L), anyCollection())).thenReturn(Map.of(
				20L, new PacienteSnapshot(20L, 7L, "Quiroga", "Pedro", null, null, null, true, true, 1L, null),
				21L, new PacienteSnapshot(21L, 7L, "Díaz", "Ana", null, null, null, true, true, 2L, null)));
		DeudasEnElAsistente herramienta = new DeudasEnElAsistente(obligaciones, mock(CobroService.class), pacientes,
				mock(PermissionGuard.class), concedido());

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of(), CTX);

		assertThat(r.filas()).extracting(f -> f.get("persona_id")).containsExactly(20L, 21L);
		assertThat(r.resumen()).containsExactly(Map.entry("deudores_ars", 2L),
				Map.entry("total_adeudado_ars", new BigDecimal("35000.00")));
		assertThat(r.filas().getFirst()).containsEntry("persona", "Quiroga, Pedro")
				.containsEntry("total_adeudado", new BigDecimal("30000.00"))
				.containsEntry("deudas_abiertas", 2L);
	}

	@Test
	void con_persona_los_totales_van_por_moneda_y_no_se_suman() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		when(obligaciones.deLaPersona(any(), eq(3L), eq(20L))).thenReturn(List.of(
				obligacion(1L, "1000.00", "ARS"),
				obligacion(2L, "500.00", "ARS"),
				obligacion(3L, "40.00", "USD")));
		CobroService cobros = mock(CobroService.class);
		when(cobros.deLaPersona(any(), eq(3L), eq(20L))).thenReturn(List.of(
				cobro(9L, "10.00", "USD")));
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(7L, 20L)).thenReturn(Optional.of(
				new PacienteSnapshot(20L, 7L, "Quiroga", "Pedro", null, null, null, true, true, 1L, null)));
		DeudasEnElAsistente herramienta = new DeudasEnElAsistente(obligaciones, cobros, pacientes,
				mock(PermissionGuard.class), concedido());

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("persona_id", 20), CTX);

		assertThat(r.resumen()).containsOnly(
				Map.entry("deuda_abierta_ars", new BigDecimal("1500.00")), Map.entry("deudas_abiertas_ars", 2),
				Map.entry("saldo_a_favor_ars", BigDecimal.ZERO), Map.entry("neto_a_pagar_ars", new BigDecimal("1500.00")),
				Map.entry("deuda_abierta_usd", new BigDecimal("40.00")), Map.entry("deudas_abiertas_usd", 1),
				Map.entry("saldo_a_favor_usd", new BigDecimal("10.00")), Map.entry("neto_a_pagar_usd", new BigDecimal("30.00")));
		assertThat(r.filas()).extracting(f -> f.get("fila")).containsExactly("DEUDA", "DEUDA", "DEUDA");
		assertThat(r.advertencias()).anyMatch(a -> a.contains("más de una moneda"));
	}

	@Test
	void organizacion_exige_permiso_organizacional_y_no_lee_al_denegar() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		var herramienta = new DeudasEnElAsistente(obligaciones, mock(CobroService.class),
				mock(PacienteDirectory.class), mock(PermissionGuard.class), concedido());
		assertThat(herramienta.ejecutar(ACTOR, Map.of("alcance", "organizacion"), CTX).sinPermiso()).isTrue();
		org.mockito.Mockito.verifyNoInteractions(obligaciones);
	}

	@Test
	void organizacion_autorizada_consulta_todas_las_sedes() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		when(obligaciones.deudoresPorSede(any(), eq(3L), eq(true))).thenReturn(List.of(
				new DeudorDelPaciente(8L, new BigDecimal("40"), 1, "ARS", 9L)));
		PermissionEvaluator evaluador = mock(PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
		var herramienta = new DeudasEnElAsistente(obligaciones, mock(CobroService.class),
				mock(PacienteDirectory.class), mock(PermissionGuard.class), evaluador);
		var resultado = herramienta.ejecutar(ACTOR, Map.of("alcance", "organizacion"), CTX);
		assertThat(resultado.filas().getFirst()).containsEntry("sede_id", 9L);
		assertThat(resultado.resumen()).containsEntry("total_adeudado_ars", new BigDecimal("40"));
	}

	@Test
	void totales_y_cantidad_no_se_truncan_y_la_sede_se_etiqueta() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		var datos = java.util.stream.LongStream.rangeClosed(1, 35)
				.mapToObj(i -> new DeudorDelPaciente(i, BigDecimal.ONE, 1, "ARS", 3L)).toList();
		when(obligaciones.deudoresPorSede(any(), eq(3L), eq(false))).thenReturn(datos);
		var herramienta = new DeudasEnElAsistente(obligaciones, mock(CobroService.class),
				mock(PacienteDirectory.class), mock(PermissionGuard.class), concedido());
		var resultado = herramienta.ejecutar(ACTOR, Map.of(), CTX);
		assertThat(resultado.filas()).hasSize(DeudasEnElAsistente.TOPE);
		assertThat(resultado.filas().getFirst()).containsEntry("sede_id", 3L);
		assertThat(resultado.resumen()).containsEntry("deudores_ars", 35L).containsEntry("total_adeudado_ars", new BigDecimal("35"));
		assertThat(resultado.advertencias()).anyMatch(a -> a.contains("35 resultados"));
	}

	@Test
	void vacio_informa_ausencia_y_cantidad_cero() {
		var herramienta = new DeudasEnElAsistente(mock(ObligacionService.class), mock(CobroService.class),
				mock(PacienteDirectory.class), mock(PermissionGuard.class), concedido());
		var resultado = herramienta.ejecutar(ACTOR, Map.of(), CTX);
		assertThat(resultado.filas()).isEmpty();
		assertThat(resultado.advertencias()).contains("Nadie tiene deudas abiertas como paciente.");
	}

	@Test
	void con_una_moneda_las_cifras_van_sin_sufijo_y_sin_nombre_y_el_detalle_queda_en_filas() {
		ObligacionService obligaciones = mock(ObligacionService.class);
		when(obligaciones.deLaPersona(any(), eq(3L), eq(20L))).thenReturn(List.of(obligacion(1L, "1000.00", "ARS")));

		ResultadoDeHerramienta r = deLaPersona(obligaciones);

		assertThat(r.resumen()).containsOnlyKeys("deuda_abierta", "deudas_abiertas", "saldo_a_favor",
				"neto_a_pagar", "moneda").containsEntry("deuda_abierta", new BigDecimal("1000.00"));
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("fila", "DEUDA")
				.containsKey("dia").doesNotContainKeys("persona", "persona_id", "dia_devengada"));
	}

	@Test
	void sin_deudas_no_hay_filas_pero_el_resumen_dice_cero() {
		ResultadoDeHerramienta r = deLaPersona(mock(ObligacionService.class));

		assertThat(r.filas()).isEmpty();
		assertThat(r.resumen()).containsEntry("deuda_abierta", BigDecimal.ZERO).containsEntry("deudas_abiertas", 0)
				.doesNotContainKeys("persona", "persona_id");
		assertThat(r.filasConResumen()).hasSize(1);
	}

	private static ResultadoDeHerramienta deLaPersona(ObligacionService obligaciones) {
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(7L, 20L)).thenReturn(Optional.of(
				new PacienteSnapshot(20L, 7L, "Quiroga", "Pedro", null, null, null, true, true, 1L, null)));
		return new DeudasEnElAsistente(obligaciones, mock(CobroService.class), pacientes,
				mock(PermissionGuard.class), concedido()).ejecutar(ACTOR, Map.of("persona_id", 20), CTX);
	}

	private static ObligacionView obligacion(long id, String saldo, String moneda) {
		BigDecimal importe = new BigDecimal(saldo);
		return new ObligacionView(id, 3L, null, 20L, "PACIENTE", null, importe, importe, moneda, "PENDIENTE",
				1L, "Kinesiologia", importe, Instant.parse("2026-11-01T12:00:00Z").plusSeconds(id), null, null, 0L,
				null, null, false, null, null, null, null, null);
	}

	private static CobroView cobro(long id, String saldoAFavor, String moneda) {
		BigDecimal saldo = new BigDecimal(saldoAFavor);
		return new CobroView(id, 3L, 20L, saldo, moneda, 1, Instant.parse("2026-11-02T12:00:00Z"), List.of(),
				List.of(), 0L, saldo, CobroView.VIGENTE, null, null, null);
	}
}
